"""Sync local CatBoost v2 model artifacts with SHA-256 verification.

Copies the reviewed model artifacts from ``RehealthCore_website/backend/models``
into ``model-service/models`` (which is gitignored except ``.gitkeep``) and
verifies SHA-256 checksums for every file.
"""

from __future__ import annotations

import argparse
import hashlib
import os
import shutil
import sys
from dataclasses import dataclass
from pathlib import Path

ARTIFACT_FILES: tuple[str, ...] = (
    "rehealth_v2_final.pkl",
    "feature_cols_v2.pkl",
    "cat_cols_v2.pkl",
    "model_meta_v2.json",
)


@dataclass(frozen=True)
class SyncedArtifact:
    filename: str
    source: Path
    destination: Path
    sha256: str
    size_bytes: int


def default_source_dir() -> Path:
    env_dir = os.environ.get("REHEALTH_MODEL_SOURCE_DIR", "").strip()
    if env_dir:
        return Path(env_dir)
    # e:\DISK_D\Project\rehealth_tongbu\model-service\scripts\sync_local_artifacts.py
    # -> e:\DISK_D\Project\Rehealth_AI\RehealthCore_website\backend\models
    project_root = Path(__file__).resolve().parents[3]
    return project_root / "Rehealth_AI" / "RehealthCore_website" / "backend" / "models"


def default_dest_dir() -> Path:
    return Path(__file__).resolve().parents[1] / "models"


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()


def sync_artifacts(
    source_dir: Path,
    dest_dir: Path,
    filenames: tuple[str, ...] = ARTIFACT_FILES,
    *,
    verify_only: bool = False,
) -> list[SyncedArtifact]:
    """Copy (unless ``verify_only``) and SHA-256 verify all required artifacts."""
    if not source_dir.is_dir():
        raise FileNotFoundError(f"Source artifact directory not found: {source_dir}")
    if not verify_only:
        dest_dir.mkdir(parents=True, exist_ok=True)

    results: list[SyncedArtifact] = []
    for name in filenames:
        src = source_dir / name
        dst = dest_dir / name
        if not src.is_file():
            raise FileNotFoundError(f"Missing required source artifact: {src}")
        src_digest = sha256_file(src)
        if not verify_only:
            tmp_dst = dest_dir / f".{name}.tmp"
            shutil.copy2(src, tmp_dst)
            tmp_dst.replace(dst)
        if not dst.is_file():
            raise FileNotFoundError(f"Missing destination artifact: {dst}")
        dst_digest = sha256_file(dst)
        if dst_digest != src_digest:
            raise RuntimeError(
                f"SHA-256 mismatch for {name}: source={src_digest} dest={dst_digest}"
            )
        results.append(
            SyncedArtifact(
                filename=name,
                source=src,
                destination=dst,
                sha256=dst_digest,
                size_bytes=dst.stat().st_size,
            )
        )
    return results


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Copy and SHA-256 verify local ReHealth CatBoost model artifacts."
    )
    parser.add_argument("--source", type=Path, default=default_source_dir())
    parser.add_argument("--dest", type=Path, default=default_dest_dir())
    parser.add_argument(
        "--verify-only",
        action="store_true",
        help="Verify destination artifacts match source SHA-256 without copying.",
    )
    args = parser.parse_args(argv)

    try:
        synced = sync_artifacts(args.source, args.dest, verify_only=args.verify_only)
    except Exception as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1

    action = "Verified" if args.verify_only else "Synced"
    for item in synced:
        print(f"{action} {item.filename} ({item.size_bytes} bytes) sha256={item.sha256}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
