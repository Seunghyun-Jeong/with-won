package com.withwon.customer.incident.service;

import com.withwon.domain.incident.IncidentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 고객 앱 신청 진행 현황 화면에 "바뀌었으니 다시 조회하라"는 신호(event: changed)를 보낸다. 데이터는 싣지 않는다(화면이 기존 조회 API로 받아 권한 검사도 그쪽이 한다).
 * 백엔드 파드가 2~4개이고 Redis가 없어 파드끼리 이벤트를 나눌 수 없다. 그래서 변경 이벤트를 발행하지 않고,
 * 파드마다 자기에게 연결된 사건만 DB의 버전 값으로 확인한다. 연결이 없는 파드는 DB를 부르지 않는다.
 */
@Service
public class CustomerProgressStreamService {
    private static final Logger log = LoggerFactory.getLogger(CustomerProgressStreamService.class);

    static final long EMITTER_TIMEOUT_MS = 30 * 60_000L;
    // 파드가 여러 개이고 Redis가 없어 이벤트를 나눌 수 없으므로, 파드마다 DB를 이 간격으로 확인한다.
    static final long CHECK_DELAY_MS = 3_000;
    // ALB 유휴 타임아웃 60초보다 짧게 잡는다.
    static final long HEARTBEAT_INTERVAL_MS = 20_000;

    // AI 작업 폴러가 Boot 기본 스케줄러 스레드를 수십 초~2분씩 잡아 신호와 heartbeat가 밀리므로 전용 스레드를 쓴다.
    // 스케줄러를 빈으로 등록하면 Boot 기본 스케줄러가 안 만들어져 다른 @Scheduled가 이 스레드로 몰리기 때문에 직접 들고 있는다.
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(task -> {
        var thread = new Thread(task, "progress-stream");
        thread.setDaemon(true);
        return thread;
    });
    private final IncidentRepository incidents;
    private final Map<Long, Set<SseEmitter>> emitters = new ConcurrentHashMap<>();
    private final Map<Long, String> fingerprints = new ConcurrentHashMap<>();

    public CustomerProgressStreamService(IncidentRepository incidents) {
        this.incidents = incidents;
    }

    @PostConstruct
    void start() {
        executor.scheduleWithFixedDelay(() -> runSafely("확인", this::checkChanges), CHECK_DELAY_MS, CHECK_DELAY_MS, TimeUnit.MILLISECONDS);
        executor.scheduleAtFixedRate(() -> runSafely("heartbeat", this::heartbeat), HEARTBEAT_INTERVAL_MS, HEARTBEAT_INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }

    // 예외가 나면 ScheduledExecutorService가 그 반복을 멈추므로 로그만 남기고 다음 주기를 이어 간다.
    private void runSafely(String name, Runnable task) {
        try {
            task.run();
        } catch (RuntimeException failure) {
            log.warn("진행 현황 스트림 {} 실패", name, failure);
        }
    }

    public SseEmitter subscribe(Long incidentId) {
        return subscribe(incidentId, new SseEmitter(EMITTER_TIMEOUT_MS));
    }

    SseEmitter subscribe(Long incidentId, SseEmitter emitter) {
        // 연결 시점의 값을 기준으로 삼아야 연결 직후의 변경도 놓치지 않는다.
        if (!fingerprints.containsKey(incidentId)) {
            fingerprintsOf(List.of(incidentId)).forEach(fingerprints::putIfAbsent);
        }
        emitters.compute(incidentId, (id, set) -> {
            var next = set == null ? ConcurrentHashMap.<SseEmitter>newKeySet() : set;
            next.add(emitter);
            return next;
        });
        emitter.onCompletion(() -> remove(incidentId, emitter));
        emitter.onTimeout(emitter::complete);
        emitter.onError(error -> remove(incidentId, emitter));
        return emitter;
    }

    void checkChanges() {
        var connected = List.copyOf(emitters.keySet());
        if (connected.isEmpty()) return;
        fingerprintsOf(connected).forEach((incidentId, current) -> {
            var previous = fingerprints.put(incidentId, current);
            if (previous != null && !previous.equals(current)) send(incidentId, SseEmitter.event().name("changed").data(""));
        });
    }

    void heartbeat() {
        emitters.keySet().forEach(incidentId -> send(incidentId, SseEmitter.event().comment("ping")));
    }

    private Map<Long, String> fingerprintsOf(List<Long> incidentIds) {
        var result = new ConcurrentHashMap<Long, String>();
        incidents.findProgressVersions(incidentIds).forEach(row -> result.put(row.getIncidentId(),
                row.getIncidentVersion() + ":" + row.getApplicationVersionSum() + ":" + row.getApplicationCount()));
        return result;
    }

    private void send(Long incidentId, SseEmitter.SseEventBuilder event) {
        var targets = emitters.get(incidentId);
        if (targets == null) return;
        for (var emitter : new ArrayList<>(targets)) {
            try {
                emitter.send(event);
            } catch (IOException | IllegalStateException disconnected) {
                log.debug("진행 현황 스트림 전송 실패로 연결 제거: incidentId={}", incidentId);
                remove(incidentId, emitter);
            }
        }
    }

    private void remove(Long incidentId, SseEmitter emitter) {
        emitters.computeIfPresent(incidentId, (id, set) -> {
            set.remove(emitter);
            if (!set.isEmpty()) return set;
            fingerprints.remove(id);
            return null;
        });
    }
}
