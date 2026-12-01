"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { EmployeeApiError, employeeRequest } from "../../employee-service";

type EvidenceFile = { evidenceFileId: number; documentType: string | null };

export function LiveEvidence({ incidentId }: { incidentId: string }) {
  const [files, setFiles] = useState<EvidenceFile[]>();
  const router = useRouter();
  useEffect(() => {
    const controller = new AbortController();
    employeeRequest<{ evidenceFiles: EvidenceFile[] }>(
      `employee/incidents/${encodeURIComponent(incidentId)}/review-data`, { signal: controller.signal },
    ).then(({ evidenceFiles }) => setFiles(evidenceFiles))
      .catch((error: unknown) => {
        if (controller.signal.aborted) return;
        const status = error instanceof EmployeeApiError ? error.status : 0;
        const state = status === 401 ? "session" : status === 403 ? "access" : "error";
        router.replace(`/incidents/status?state=${state}`);
      });
    return () => controller.abort();
  }, [incidentId, router]);
  return files?.length ? files.map((file) => (
    <tr key={file.evidenceFileId}><th>{file.documentType ?? "—"}</th><td>—</td><td>—</td></tr>
  )) : <tr><td colSpan={3}>{files ? "표시할 증빙 자료가 없습니다." : "처리 중"}</td></tr>;
}
