import hashlib
import pytest

from scripts.sync_local_artifacts import ARTIFACT_FILES, main, sync_artifacts


def test_sync_artifacts_copies_and_verifies_sha256(tmp_path):
    source = tmp_path / "src"
    dest = tmp_path / "dst"
    source.mkdir()

    expected_hashes = {}
    for name in ARTIFACT_FILES:
        content = f"payload-for-{name}".encode("utf-8")
        (source / name).write_bytes(content)
        expected_hashes[name] = hashlib.sha256(content).hexdigest()

    synced = sync_artifacts(source, dest)

    assert [item.filename for item in synced] == list(ARTIFACT_FILES)
    for item in synced:
        assert item.destination.is_file()
        assert item.sha256 == expected_hashes[item.filename]

    # Verify-only passes when files match
    verified = sync_artifacts(source, dest, verify_only=True)
    assert len(verified) == len(ARTIFACT_FILES)


def test_sync_artifacts_verify_only_detects_mismatch_and_missing_source(tmp_path):
    source = tmp_path / "src"
    dest = tmp_path / "dst"
    source.mkdir()
    dest.mkdir()

    for name in ARTIFACT_FILES:
        (source / name).write_bytes(b"good")
        (dest / name).write_bytes(b"good")

    (dest / ARTIFACT_FILES[0]).write_bytes(b"corrupted")
    with pytest.raises(RuntimeError, match="SHA-256 mismatch"):
        sync_artifacts(source, dest, verify_only=True)

    (source / ARTIFACT_FILES[0]).unlink()
    assert main(["--source", str(source), "--dest", str(dest)]) == 1
