package com.withwon.integration.ai.service;

import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.AiJobRepository;
import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.ai.JobType;
import com.withwon.integration.ai.dto.MaskLabel;
import com.withwon.integration.ai.dto.MaskLabel.Kind;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 사건의 가명 라벨 매핑 테이블(mask_label)을 읽고 쓰는 한 곳이다.
 *
 * <p>mask_label 테이블이 아직 없어서 당분간 READ 작업의 result_data에 그 작업이 새로 매긴 라벨을 둔다:
 * {"newLabels":[{"label","kind","value"}]}. 사건 전체 매핑 테이블은 그 사건의 DONE인 READ 작업 result_data를 id 순으로 이어 붙인 것이다.
 * 실패한 작업의 라벨은 저장하지 않으므로 번호가 비지 않는다.
 *
 * <p>최종 위치는 V2 mask_labels 테이블(incident_id, label, kind, value, UNIQUE)로 팀원과 정할 것이다. 바꿀 때 이 클래스만 고친다.
 * 라벨의 실제 값은 은행 안에만 두는 값이라 masked_chunks처럼 밖으로 보내도 되는 컬럼에는 넣지 않는다.
 */
@Component
public class MaskLabelStore {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final AiJobRepository jobs;

    public MaskLabelStore(AiJobRepository jobs) {
        this.jobs = jobs;
    }

    /**
     * 사건의 지금까지 매긴 라벨 전체. 서버가 여러 대라 같은 사건의 READ 작업이 동시에 돌면 서로의 결과를 못 보고 같은 라벨([피해자] 등)을
     * 각자 새 라벨로 저장한다. 라벨과 값이 모두 같은 것은 하나로 읽는다. 같은 라벨에 값이 다른 것은 남겨서 LabelLinker가 드러내게 한다.
     */
    public List<MaskLabel> labels(long incidentId) {
        Set<MaskLabel> labels = new LinkedHashSet<>();
        for (AiJob job : jobs.findAllByIncidentIdAndJobTypeAndStatusOrderByIdAsc(incidentId, JobType.READ, JobStatus.DONE)) {
            for (JsonNode label : JSON.readTree(job.getResultData()).path("newLabels")) {
                labels.add(new MaskLabel(label.path("label").stringValue(),
                        Kind.valueOf(label.path("kind").stringValue()), label.path("value").stringValue()));
            }
        }
        return List.copyOf(labels);
    }

    /** READ 작업 result_data에 저장할 JSON 문자열. newLabels는 이 작업이 새로 매긴 라벨만이다. */
    public String resultData(List<MaskLabel> newLabels) {
        List<Map<String, String>> items = new ArrayList<>();
        for (MaskLabel label : newLabels) {
            Map<String, String> item = new LinkedHashMap<>();
            item.put("label", label.label());
            item.put("kind", label.kind().name());
            item.put("value", label.value());
            items.add(item);
        }
        return JSON.writeValueAsString(Map.of("newLabels", items));
    }
}
