"""
모델 가중치 준비 (vLLM 파드의 init 컨테이너에서 실행)

  S3 에 이미 있으면  → S3 에서 받는다 (같은 리전, 빠름)
  S3 에 없으면(처음)  → Hugging Face 에서 받고 → S3 에 올려 둔다 → 다음부터는 S3 에서

완료 표시: s3://<bucket>/models/<hf_id>/.complete  (업로드가 중간에 끊기면 표시가 없어 다음에 다시 받음)
"""
import os
import sys
import subprocess
import pathlib
import time
from concurrent.futures import ThreadPoolExecutor

BUCKET = os.environ["MODEL_BUCKET"]
HF_ID = os.environ["HF_MODEL_ID"]
DEST = pathlib.Path(os.environ.get("MODEL_DIR", "/models/model"))
PREFIX = f"models/{HF_ID}/"
MARKER = PREFIX + ".complete"
WORKERS = 8


def log(msg):
    print(f"[fetch-model] {time.strftime('%H:%M:%S')} {msg}", flush=True)


def ensure_boto3():
    try:
        import boto3  # noqa: F401
    except ImportError:
        log("boto3 설치")
        subprocess.check_call(
            [sys.executable, "-m", "pip", "install", "--quiet", "--target", "/tmp/pylib", "boto3==1.44.14"]
        )
        sys.path.insert(0, "/tmp/pylib")


def s3_has_marker(s3):
    try:
        s3.head_object(Bucket=BUCKET, Key=MARKER)
        return True
    except s3.exceptions.ClientError:
        return False


def download_from_s3(s3):
    keys = []
    paginator = s3.get_paginator("list_objects_v2")
    for page in paginator.paginate(Bucket=BUCKET, Prefix=PREFIX):
        for obj in page.get("Contents", []):
            if obj["Key"] != MARKER:
                keys.append(obj["Key"])
    log(f"S3 → 노드: 파일 {len(keys)}개")

    def one(key):
        target = DEST / key[len(PREFIX):]
        target.parent.mkdir(parents=True, exist_ok=True)
        s3.download_file(BUCKET, key, str(target))

    with ThreadPoolExecutor(WORKERS) as pool:
        list(pool.map(one, keys))


def download_from_hf():
    from huggingface_hub import snapshot_download  # vLLM 이미지에 포함

    log(f"Hugging Face → 노드: {HF_ID} (처음 한 번만, 수십 GB 라 오래 걸림)")
    snapshot_download(repo_id=HF_ID, local_dir=str(DEST), token=os.environ.get("HF_TOKEN") or None)


def upload_to_s3(s3):
    files = [p for p in DEST.rglob("*") if p.is_file() and ".cache" not in p.parts]
    log(f"노드 → S3: 파일 {len(files)}개 (다음부터는 S3 에서 받음)")

    def one(path):
        s3.upload_file(str(path), BUCKET, PREFIX + str(path.relative_to(DEST)))

    with ThreadPoolExecutor(WORKERS) as pool:
        list(pool.map(one, files))
    s3.put_object(Bucket=BUCKET, Key=MARKER, Body=b"ok")


def main():
    if (DEST / "config.json").exists():
        log("이미 노드에 있음 → 건너뜀")
        return
    DEST.mkdir(parents=True, exist_ok=True)
    ensure_boto3()
    import boto3

    s3 = boto3.client("s3", region_name=os.environ.get("AWS_REGION", "ap-northeast-2"))
    started = time.time()
    if s3_has_marker(s3):
        download_from_s3(s3)
    else:
        download_from_hf()
        upload_to_s3(s3)
    log(f"완료 ({int(time.time() - started)}초)")


if __name__ == "__main__":
    main()
