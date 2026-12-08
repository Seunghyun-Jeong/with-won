package com.withwon.employee.analysis.controller;

import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.ai.JobType;

public record AiJobResponse(long jobId, JobType jobType, JobStatus jobStatus) {
}
