output "db_identifier" {
  description = "infra.sh 가 RDS start/stop 할 때 쓴다"
  value       = aws_db_instance.this.identifier
}

output "db_address" {
  value = aws_db_instance.this.address
}

output "db_port" {
  value = aws_db_instance.this.port
}

output "db_name" {
  value = aws_db_instance.this.db_name
}

output "db_master_secret_arn" {
  description = "RDS 가 관리하는 마스터 비번 (JSON: username, password)"
  value       = aws_db_instance.this.master_user_secret[0].secret_arn
}

output "llm_models_bucket" {
  description = "로컬 LLM 가중치 보관 (45-platform 의 vLLM 이 시작할 때 여기서 받는다)"
  value       = aws_s3_bucket.llm_models.bucket
}

output "llm_models_bucket_arn" {
  value = aws_s3_bucket.llm_models.arn
}

output "sbom_bucket" {
  description = "SBOM 저장소. CI 변수 SBOM_BUCKET 에 이 값"
  value       = aws_s3_bucket.sbom.bucket
}

output "sbom_bucket_arn" {
  value = aws_s3_bucket.sbom.arn
}

output "db_engine_version" {
  description = "실제 MySQL 버전 (SBOM 에이전트 자산 목록용)"
  value       = aws_db_instance.this.engine_version_actual
}

output "sbom_events_queue_url" {
  description = "SBOM 업로드 이벤트 큐 (보안 에이전트가 롱 폴링)"
  value       = aws_sqs_queue.sbom_events.url
}

output "sbom_events_queue_arn" {
  value = aws_sqs_queue.sbom_events.arn
}

output "evidence_bucket" {
  description = "WITH WON 증빙 원본 버킷 (백엔드 WITHWON_EVIDENCE_S3_BUCKET)"
  value       = aws_s3_bucket.docs["evidence"].bucket
}

output "evidence_bucket_arn" {
  value = aws_s3_bucket.docs["evidence"].arn
}

output "samples_bucket" {
  description = "시연용·과거 사건 서류 원본 보관함 (사람이 올리고 백엔드는 읽기만)"
  value       = aws_s3_bucket.docs["samples"].bucket
}

output "samples_bucket_arn" {
  value = aws_s3_bucket.docs["samples"].arn
}
