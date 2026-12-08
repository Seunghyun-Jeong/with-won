# ===========================================================================
# SBOM 업로드 이벤트 → SQS (2026-12-01)
#   CI 가 apps/<이미지>/latest.cdx.json 을 올리는 순간 → 큐에 메시지 → 보안 에이전트가 바로 재검사
#   큐 방식이라 에이전트에 들어오는 주소(인그레스)가 필요 없다 (에이전트가 꺼내 간다)
#   클러스터가 꺼져 있는 동안 쌓인 메시지는 다음 up 때 처리 (2일 보관)
#   SQS 는 메시지 수만큼 과금 → 사실상 0원이라 영구 레이어에 둔다
# ===========================================================================
resource "aws_sqs_queue" "sbom_events" {
  name                       = "${local.prefix}-sbom-events"
  message_retention_seconds  = 172800 # 2일
  visibility_timeout_seconds = 300    # 검사 한 번(최대 수 분) 동안 다른 처리기에 안 보이게
  receive_wait_time_seconds  = 20     # 롱 폴링 (빈 응답 요청 수 줄이기)
  sqs_managed_sse_enabled    = true
}

resource "aws_sqs_queue_policy" "sbom_events" {
  queue_url = aws_sqs_queue.sbom_events.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Sid       = "AllowSbomBucketEvents"
        Effect    = "Allow"
        Principal = { Service = "s3.amazonaws.com" }
        Action    = "sqs:SendMessage"
        Resource  = aws_sqs_queue.sbom_events.arn
        Condition = {
          ArnEquals    = { "aws:SourceArn" = aws_s3_bucket.sbom.arn }
          StringEquals = { "aws:SourceAccount" = data.aws_caller_identity.current.account_id }
        }
      },
      {
        Sid       = "DenyInsecureTransport"
        Effect    = "Deny"
        Principal = "*"
        Action    = "sqs:*"
        Resource  = aws_sqs_queue.sbom_events.arn
        Condition = { Bool = { "aws:SecureTransport" = "false" } }
      },
    ]
  })
}

# latest.cdx.json 만 (태그별 이력 파일 업로드는 무시)
resource "aws_s3_bucket_notification" "sbom" {
  bucket = aws_s3_bucket.sbom.id

  queue {
    queue_arn     = aws_sqs_queue.sbom_events.arn
    events        = ["s3:ObjectCreated:*"]
    filter_prefix = "apps/"
    filter_suffix = "latest.cdx.json"
  }

  depends_on = [aws_sqs_queue_policy.sbom_events]
}
