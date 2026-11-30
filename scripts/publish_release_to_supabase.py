#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
ShelfGuard (鲜盾) - CI/CD Release Publisher to Supabase
用于在 GitHub Actions 中自动将编译好的 APK 上传至 Supabase Storage，
并将版本元数据（版本号、更新日志、直链下载地址）自动写入 public.app_releases 表。
"""

import os
import sys
import json
import hashlib
import argparse
import urllib.request
import urllib.error

try:
    if sys.stdout.encoding.lower() != 'utf-8':
        sys.stdout.reconfigure(encoding='utf-8')
except Exception:
    pass


def calculate_sha256(filepath: str) -> str:
    hasher = hashlib.sha256()
    with open(filepath, 'rb') as f:
        while chunk := f.read(65536):
            hasher.update(chunk)
    return hasher.hexdigest()


def ensure_bucket_exists(supabase_url: str, supabase_key: str, bucket: str):
    clean_url = supabase_url.rstrip('/')
    endpoint = f"{clean_url}/storage/v1/bucket"
    payload = {
        "id": bucket,
        "name": bucket,
        "public": True
    }
    req = urllib.request.Request(
        url=endpoint,
        data=json.dumps(payload).encode('utf-8'),
        headers={
            "Authorization": f"Bearer {supabase_key}",
            "apikey": supabase_key,
            "Content-Type": "application/json"
        },
        method="POST"
    )
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            print(f"[Supabase] 公开存储桶 '{bucket}' 初始化就绪。")
    except urllib.error.HTTPError as e:
        # 400 or 409 means bucket already exists, which is expected
        pass
    except Exception as e:
        print(f"[Supabase] 检查存储桶提示: {e}")


def upload_apk_to_storage(supabase_url: str, supabase_key: str, bucket: str, filename: str, apk_path: str) -> str:
    ensure_bucket_exists(supabase_url, supabase_key, bucket)
    clean_url = supabase_url.rstrip('/')
    endpoint = f"{clean_url}/storage/v1/object/{bucket}/{filename}"
    
    file_size = os.path.getsize(apk_path)
    print(f"[Supabase] 正在上传 APK: {filename} ({file_size / (1024*1024):.2f} MB)...")
    
    with open(apk_path, 'rb') as f:
        data = f.read()

    req = urllib.request.Request(
        url=endpoint,
        data=data,
        headers={
            "Authorization": f"Bearer {supabase_key}",
            "apikey": supabase_key,
            "Content-Type": "application/vnd.android.package-archive",
            "x-upsert": "true"
        },
        method="POST"
    )

    try:
        with urllib.request.urlopen(req, timeout=120) as resp:
            resp_body = resp.read().decode('utf-8')
            print(f"[Supabase] APK 上传成功: {resp_body}")
    except urllib.error.HTTPError as e:
        err_body = e.read().decode('utf-8', errors='ignore')
        print(f"[ERROR] 上传 APK 到 Storage 失败 (HTTP {e.code}): {err_body}")
        raise

    public_download_url = f"{clean_url}/storage/v1/object/public/{bucket}/{filename}"
    return public_download_url


def insert_app_release(
    supabase_url: str,
    supabase_key: str,
    version_code: int,
    version_name: str,
    release_title: str,
    release_notes: str,
    download_url: str,
    apk_size: int,
    is_force_update: bool
):
    clean_url = supabase_url.rstrip('/')
    endpoint = f"{clean_url}/rest/v1/app_releases"

    payload = {
        "version_code": version_code,
        "version_name": version_name,
        "release_title": release_title,
        "release_notes": release_notes,
        "download_url": download_url,
        "apk_size": apk_size,
        "is_force_update": is_force_update
    }

    print(f"[Supabase] 正在写入版本记录: v{version_name} (Build {version_code})...")
    req = urllib.request.Request(
        url=endpoint,
        data=json.dumps(payload).encode('utf-8'),
        headers={
            "Authorization": f"Bearer {supabase_key}",
            "apikey": supabase_key,
            "Content-Type": "application/json",
            "Prefer": "return=representation"
        },
        method="POST"
    )

    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            resp_body = resp.read().decode('utf-8')
            print(f"[Supabase] 版本记录发布成功: {resp_body}")
    except urllib.error.HTTPError as e:
        err_body = e.read().decode('utf-8', errors='ignore')
        print(f"[ERROR] 写入 app_releases 记录失败 (HTTP {e.code}): {err_body}")
        raise


def main():
    parser = argparse.ArgumentParser(description="ShelfGuard Release to Supabase")
    parser.add_argument("--apk-path", required=True, help="Path to compiled app-release.apk")
    parser.add_argument("--extra-apk-path", action="append", default=[], help="Additional ABI APK path(s) to upload to Supabase Storage")
    parser.add_argument("--version-name", required=True, help="Version name (e.g. 1.0.1)")
    parser.add_argument("--version-code", type=int, required=True, help="Version code (e.g. 2)")
    parser.add_argument("--release-title", default="", help="Release title")
    parser.add_argument("--release-notes", default="", help="Release notes markdown/text")
    parser.add_argument("--download-url", default="", help="Override direct download url if already hosted")
    parser.add_argument("--bucket", default="releases", help="Supabase storage bucket name")
    parser.add_argument("--is-force-update", action="store_true", help="Whether this update is mandatory")
    parser.add_argument("--supabase-url", default="", help="Supabase Project URL")
    parser.add_argument("--supabase-key", default="", help="Supabase Service Role Key")

    args = parser.parse_args()

    if not os.path.isfile(args.apk_path):
        print(f"[ERROR] APK 文件不存在: {args.apk_path}")
        sys.exit(1)

    apk_size = os.path.getsize(args.apk_path)
    sha256 = calculate_sha256(args.apk_path)
    print("=" * 60)
    print(f"ShelfGuard (鲜盾) 自动发布")
    print(f"版本: v{args.version_name} (Build {args.version_code})")
    print(f"文件: {args.apk_path} ({apk_size} bytes)")
    print(f"SHA256: {sha256}")
    print("=" * 60)

    supabase_url = args.supabase_url or os.environ.get("SUPABASE_URL", "").strip()
    supabase_key = args.supabase_key or os.environ.get("SUPABASE_SERVICE_ROLE_KEY", "").strip() or os.environ.get("SUPABASE_KEY", "").strip()

    if not supabase_url or not supabase_key:
        print("[INFO] 未检测到 SUPABASE_URL 或 SUPABASE_SERVICE_ROLE_KEY 环境变量，跳过 Supabase 发布。")
        print("[INFO] 如果需要自动推送到 Supabase，请在 GitHub 仓库 Settings -> Secrets 中配置。")
        sys.exit(0)

    filename = os.path.basename(args.apk_path)
    title = args.release_title or f"鲜盾 {args.version_name} 正式发布"
    notes = args.release_notes or "性能优化与功能体验升级"

    try:
        download_url = args.download_url.strip()
        if download_url:
            print(f"[Supabase] 已指定外部下载直链（GitHub Releases），跳过 Supabase Storage 上传，仅写入版本元数据。")
        else:
            try:
                download_url = upload_apk_to_storage(
                    supabase_url=supabase_url,
                    supabase_key=supabase_key,
                    bucket=args.bucket,
                    filename=filename,
                    apk_path=args.apk_path
                )
                for extra_path in args.extra_apk_path:
                    extra_path = extra_path.strip()
                    if not extra_path or not os.path.isfile(extra_path):
                        continue
                    try:
                        upload_apk_to_storage(
                            supabase_url=supabase_url,
                            supabase_key=supabase_key,
                            bucket=args.bucket,
                            filename=os.path.basename(extra_path),
                            apk_path=extra_path
                        )
                    except Exception as extra_err:
                        print(f"[WARN] 上传附加 ABI 安装包 ({extra_path}) 失败: {extra_err}")
            except Exception as e:
                print(f"[WARN] 上传到 Supabase Storage 出现异常: {e}")
                github_repo = os.environ.get("GITHUB_REPOSITORY", "wade6716/ShelfGuard")
                tag_name = os.environ.get("TAG_NAME", f"v{args.version_name}")
                download_url = f"https://github.com/{github_repo}/releases/download/{tag_name}/{filename}"
                print(f"[WARN] 降级使用 GitHub Releases 下载地址: {download_url}")

        insert_app_release(
            supabase_url=supabase_url,
            supabase_key=supabase_key,
            version_code=args.version_code,
            version_name=args.version_name,
            release_title=title,
            release_notes=notes,
            download_url=download_url,
            apk_size=apk_size,
            is_force_update=args.is_force_update
        )

        print("\n" + "=" * 60)
        print("🎉 自动化发布完成！客户端现已可接收新版本通知：")
        print(f"直链地址: {download_url}")
        print("=" * 60)

    except Exception as e:
        print(f"[ERROR] 发布过程异常: {e}")
        sys.exit(1)


if __name__ == "__main__":
    main()
