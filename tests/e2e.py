#!/usr/bin/env python3
"""End-to-end acceptance test for the Mind Canvas base chain.

Prerequisites:
  * MySQL is running and reachable via the mysql client defaults file.
  * The Spring Boot service is already running (BASE_URL, default :8080).
  * Port 8000 (IMAGE_SERVICE_PORT) is free: this script starts and stops its
    own FastAPI process.

Run from the repository root:
    image-service/.venv/bin/python tests/e2e.py
    Windows: image-service/.venv-win/Scripts/python.exe tests/e2e.py

Environment overrides:
    BASE_URL, IMAGE_SERVICE_PORT, APP_FILE_STORAGE_ROOT,
    MYSQL_DEFAULTS_FILE, MYSQL_DATABASE
"""

from __future__ import annotations

import hashlib
import io
import json
import os
import shutil
import signal
import subprocess
import sys
import tempfile
import time
import traceback
import uuid
from pathlib import Path

import httpx
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
IMAGE_SERVICE_DIR = ROOT / "image-service"
VENV_PYTHON = (
    IMAGE_SERVICE_DIR / ".venv-win" / "Scripts" / "python.exe"
    if os.name == "nt"
    else IMAGE_SERVICE_DIR / ".venv" / "bin" / "python"
)
BASE_URL = os.environ.get("BASE_URL", "http://127.0.0.1:8080").rstrip("/")
IMAGE_PORT = int(os.environ.get("IMAGE_SERVICE_PORT", "8000"))
IMAGE_URL = f"http://127.0.0.1:{IMAGE_PORT}"
DATA_ROOT = Path(os.environ.get("APP_FILE_STORAGE_ROOT", str(ROOT / "data"))).resolve()
MYSQL_DEFAULTS_FILE = Path(
    os.environ.get("MYSQL_DEFAULTS_FILE", str(Path.home() / ".config/mind-canvas/mysql.cnf"))
)
MYSQL_DATABASE = os.environ.get("MYSQL_DATABASE", "mind_canvas")

BACKEND = httpx.Client(base_url=BASE_URL, timeout=60.0, trust_env=False)
IMAGE = httpx.Client(base_url=IMAGE_URL, timeout=60.0, trust_env=False)

SAMPLES = Path(tempfile.mkdtemp(prefix="mindcanvas-e2e-"))
fastapi_process: subprocess.Popen | None = None
fastapi_log = SAMPLES / "fastapi.log"
passed = 0


def check(condition: bool, message: str) -> None:
    global passed
    if not condition:
        raise AssertionError(message)
    passed += 1
    print(f"[PASS] {message}")


def approx(a: float, b: float, tolerance: float = 1e-9) -> bool:
    return abs(float(a) - float(b)) <= tolerance


def mysql(sql: str) -> str:
    command = [
        "mysql",
        f"--defaults-extra-file={MYSQL_DEFAULTS_FILE}",
        "-N",
        "-B",
        MYSQL_DATABASE,
        "-e",
        sql,
    ]
    result = subprocess.run(command, capture_output=True, text=True)
    if result.returncode != 0:
        raise RuntimeError(f"mysql failed: {result.stderr.strip()}")
    return result.stdout.strip()


def request_json(method: str, url: str, **kwargs):
    response = getattr(BACKEND, method)(url, **kwargs)
    try:
        body = response.json()
    except Exception:
        body = response.text
    return response.status_code, body


def image_json(method: str, url: str, **kwargs):
    response = getattr(IMAGE, method)(url, **kwargs)
    try:
        body = response.json()
    except Exception:
        body = response.text
    return response.status_code, body


def png_bytes(image: Image.Image) -> bytes:
    buffer = io.BytesIO()
    image.save(buffer, format="PNG")
    return buffer.getvalue()


def jpeg_bytes(image: Image.Image, quality: int = 95) -> bytes:
    buffer = io.BytesIO()
    image.save(buffer, format="JPEG", quality=quality)
    return buffer.getvalue()


def geometry_image(width: int = 1024, height: int = 768) -> Image.Image:
    image = Image.new("RGB", (width, height), "white")
    draw = ImageDraw.Draw(image)
    scale_x = width / 1024
    scale_y = height / 768

    def box(coords):
        return tuple(round(v * (scale_x if i % 2 == 0 else scale_y)) for i, v in enumerate(coords))

    draw.rectangle(box((320, 300, 620, 560)), outline="black", width=8)
    draw.polygon([box((290, 300))[0:2], box((470, 180))[0:2], box((650, 300))[0:2]],
                 outline="black", width=8)
    draw.rectangle(box((430, 440, 510, 560)), outline="black", width=6)
    draw.rectangle(box((530, 350, 590, 410)), outline="black", width=6)
    draw.line([box((150, 600))[0:2], box((150, 330))[0:2]], fill="black", width=10)
    draw.ellipse(box((70, 180, 230, 360)), outline="black", width=8)
    draw.ellipse(box((780, 240, 850, 310)), outline="black", width=8)
    draw.line([box((815, 310))[0:2], box((815, 480))[0:2]], fill="black", width=8)
    draw.line([box((815, 480))[0:2], box((770, 590))[0:2]], fill="black", width=8)
    draw.line([box((815, 480))[0:2], box((860, 590))[0:2]], fill="black", width=8)
    draw.line([box((815, 360))[0:2], box((750, 430))[0:2]], fill="black", width=8)
    draw.line([box((815, 360))[0:2], box((880, 430))[0:2]], fill="black", width=8)
    return image


def alternative_image(width: int = 2048, height: int = 1536) -> Image.Image:
    image = Image.new("RGB", (width, height), "white")
    draw = ImageDraw.Draw(image)
    sx, sy = width / 1024, height / 768

    def p(x, y):
        return (round(x * sx), round(y * sy))

    # Clearly different composition: big house on the right, small tree left.
    draw.rectangle((*p(600, 330), *p(930, 640)), outline="black", width=12)
    draw.polygon([p(560, 330), p(765, 150), p(970, 330)], outline="black", width=12)
    draw.rectangle((*p(730, 480), *p(810, 640)), outline="black", width=10)
    draw.line([p(120, 620), p(120, 410)], fill="black", width=14)
    draw.ellipse((*p(40, 270), *p(210, 440)), outline="black", width=12)
    draw.ellipse((*p(430, 120), *p(500, 190)), outline="black", width=10)
    draw.line([p(465, 190), p(465, 360)], fill="black", width=10)
    draw.line([p(465, 360), p(420, 470)], fill="black", width=10)
    draw.line([p(465, 360), p(510, 470)], fill="black", width=10)
    return image


def left_half_image() -> Image.Image:
    image = Image.new("RGB", (1024, 768), "white")
    draw = ImageDraw.Draw(image)
    draw.rectangle((80, 250, 380, 560), outline="black", width=10)
    draw.line((60, 620, 420, 620), fill="black", width=10)
    draw.ellipse((120, 120, 240, 240), outline="black", width=10)
    return image


def wait_for(url: str, expected: int, timeout: float = 30.0) -> None:
    deadline = time.time() + timeout
    last_error: Exception | None = None
    while time.time() < deadline:
        try:
            response = httpx.get(url, timeout=2.0, trust_env=False)
            if response.status_code == expected:
                return
            last_error = RuntimeError(f"status {response.status_code}")
        except Exception as exc:  # noqa: BLE001 - polling helper
            last_error = exc
        time.sleep(0.3)
    raise RuntimeError(f"service did not become ready: {url} ({last_error})")


def start_fastapi() -> None:
    global fastapi_process
    if fastapi_process is not None:
        return
    if fastapi_port_open():
        raise RuntimeError(
            f"port {IMAGE_PORT} is already in use; stop the existing image service first"
        )
    log_handle = open(fastapi_log, "ab")
    try:
        fastapi_process = subprocess.Popen(
            [str(VENV_PYTHON), "-m", "uvicorn", "app.main:app",
             "--host", "127.0.0.1", "--port", str(IMAGE_PORT)],
            cwd=IMAGE_SERVICE_DIR,
            stdin=subprocess.DEVNULL,
            stdout=log_handle,
            stderr=subprocess.STDOUT,
            start_new_session=os.name != "nt",
            creationflags=subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0,
        )
    finally:
        log_handle.close()
    wait_for(f"{IMAGE_URL}/health", 200)
    check(True, "FastAPI /health responds")


def stop_fastapi() -> None:
    global fastapi_process
    if fastapi_process is None:
        return
    if fastapi_process.poll() is None:
        try:
            if os.name == "nt":
                fastapi_process.terminate()
            else:
                os.killpg(os.getpgid(fastapi_process.pid), signal.SIGTERM)
        except ProcessLookupError:
            pass
        try:
            fastapi_process.wait(timeout=10)
        except subprocess.TimeoutExpired:
            if os.name == "nt":
                fastapi_process.kill()
            else:
                os.killpg(os.getpgid(fastapi_process.pid), signal.SIGKILL)
            fastapi_process.wait(timeout=5)
    fastapi_process = None
    deadline = time.time() + 10
    while time.time() < deadline and fastapi_port_open():
        time.sleep(0.2)


def fastapi_port_open() -> bool:
    try:
        return httpx.get(f"{IMAGE_URL}/health", timeout=0.5, trust_env=False).status_code == 200
    except Exception:
        return False


def file_sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def create_subject_case() -> tuple[str, str]:
    status, subject = request_json("post", "/subjects")
    check(status == 201, f"POST /subjects -> 201 (got {status})")
    subject_id = subject["id"]
    check(str(uuid.UUID(subject_id)) == subject_id, "subject id is a server-generated UUID")
    check(bool(subject.get("createdAt")), "subject response contains createdAt")

    status, case = request_json("post", f"/subjects/{subject_id}/cases")
    check(status == 201, f"POST /subjects/{{subjectId}}/cases -> 201 (got {status})")
    check(case["subjectId"] == subject_id, "case is linked to the subject")
    check(str(uuid.UUID(case["id"])) == case["id"], "case id is a server-generated UUID")
    return subject_id, case["id"]


def upload(case_id: str, filename: str, content: bytes, content_type: str):
    return request_json(
        "put",
        f"/cases/{case_id}/artwork",
        files={"file": (filename, content, content_type)},
    )


def submit_assessment(case_id: str, answers):
    return request_json("put", f"/cases/{case_id}/assessment", json={"answers": answers})


def main() -> None:
    print(f"Mind Canvas E2E — backend {BASE_URL}, image service {IMAGE_URL}")
    check(VENV_PYTHON.is_file(), f"image-service virtualenv exists: {VENV_PYTHON}")
    check(MYSQL_DEFAULTS_FILE.is_file(), f"mysql defaults file exists: {MYSQL_DEFAULTS_FILE}")
    wait_for(f"{BASE_URL}/cases/{uuid.uuid4()}", 404)
    check(True, "Spring Boot responds (404 for unknown case)")
    check(not fastapi_port_open(), f"image service port {IMAGE_PORT} is free before test")

    tables = set(mysql("SHOW TABLES").splitlines())
    expected_tables = {"subject", "analysis_case", "artwork", "artwork_analysis",
                       "assessment", "report", "appointment"}
    check(expected_tables <= tables, f"all designed tables exist: {sorted(tables)}")

    start_fastapi()

    # ---------- Test data ----------
    geometry_png = png_bytes(geometry_image())
    alternative_jpeg = jpeg_bytes(alternative_image())
    left_png = png_bytes(left_half_image())
    blank_png = png_bytes(Image.new("RGB", (512, 512), "white"))
    transparent_blank_png = png_bytes(Image.new("RGBA", (512, 512), (0, 0, 0, 0)))
    alpha_reference = Image.new("RGB", (512, 512), "white")
    ImageDraw.Draw(alpha_reference).rectangle((128, 128, 255, 255), fill="black")
    alpha_drawing = Image.new("RGBA", (512, 512), (0, 0, 0, 0))
    ImageDraw.Draw(alpha_drawing).rectangle((128, 128, 255, 255), fill=(0, 0, 0, 255))
    alpha_reference_png = png_bytes(alpha_reference)
    alpha_drawing_png = png_bytes(alpha_drawing)
    small_png = png_bytes(Image.new("RGB", (128, 128), "black"))
    huge_pixels_png = png_bytes(Image.new("RGB", (6000, 4000), "white"))
    corrupt = b"this is definitely not a png"
    oversized = b"\x00" * (10 * 1024 * 1024 + 1)
    for name, payload in {
        "geometry.png": geometry_png,
        "alternative.jpg": alternative_jpeg,
        "left.png": left_png,
        "blank.png": blank_png,
    }.items():
        (SAMPLES / name).write_bytes(payload)

    # ---------- A/B: subject -> case -> upload -> aggregate ----------
    subject_id, case_id = create_subject_case()
    status, aggregate = request_json("get", f"/cases/{case_id}")
    check(status == 200, "GET new case -> 200")
    check(aggregate["caseId"] == case_id and aggregate["subjectId"] == subject_id,
          "aggregate returns caseId and subjectId")
    check(aggregate["artwork"] is None, "new case has artwork=null")
    check(aggregate["artworkAnalysis"] is None, "new case has artworkAnalysis=null")
    check(aggregate["assessment"] is None, "new case has assessment=null")
    check(aggregate["readyForReport"] is False, "new case readyForReport=false")
    check(aggregate["completedAt"] is None, "new case completedAt=null")

    status, uploaded = upload(case_id, "geometry.png", geometry_png, "image/png")
    check(status == 201, f"first artwork upload -> 201 (got {status})")
    artwork_id = uploaded["artworkId"]
    check(uploaded["analysisReady"] is True, "upload reports analysisReady=true")
    check(uploaded["analysis"] is not None, "upload returns analysis")
    check(uploaded["analysis"]["width"] == 1024 and uploaded["analysis"]["height"] == 768,
          "analysis dims are the full 1024x768 canvas")

    storage_key = mysql(f"SELECT storage_key FROM artwork WHERE id = '{artwork_id}'")
    check(storage_key == f"artworks/{subject_id}/{case_id}/{artwork_id}.png",
          f"storage_key follows the documented relative path ({storage_key})")
    stored_path = DATA_ROOT / storage_key
    check(stored_path.is_file(), f"artwork file exists on disk: {stored_path}")
    check(file_sha256(stored_path) == hashlib.sha256(geometry_png).hexdigest(),
          "on-disk file bytes match the uploaded image")
    check(mysql(f"SELECT COUNT(*) FROM artwork WHERE case_id = '{case_id}'") == "1",
          "exactly one artwork row exists for the case")
    check(mysql(f"SELECT COUNT(*) FROM artwork_analysis WHERE artwork_id = '{artwork_id}'") == "1",
          "one artwork_analysis row was persisted")
    db_center_x = mysql(f"SELECT center_x FROM artwork_analysis WHERE artwork_id = '{artwork_id}'")
    check(approx(db_center_x, uploaded["analysis"]["centerX"], 1e-9),
          "persisted center_x matches the image service result")

    status, aggregate = request_json("get", f"/cases/{case_id}")
    check(status == 200 and aggregate["artwork"]["id"] == artwork_id,
          "aggregate includes the uploaded artwork")
    check(aggregate["artworkAnalysis"]["width"] == 1024, "aggregate includes the persisted analysis")
    check(aggregate["assessment"] is None and aggregate["readyForReport"] is False,
          "before assessment: assessment=null, readyForReport=false")

    # Filename/content-type are never trusted; the real PNG content decides.
    _, sniff_case = create_subject_case()
    status, sniffed = upload(sniff_case, "not-an-image.txt", geometry_png, "text/plain")
    check(status == 201 and sniffed["analysisReady"] is True,
          "PNG content is accepted despite a misleading filename/content type")
    check(sniffed["contentType"] == "image/png", "content type is derived from actual bytes")

    # ---------- C: DASS-21 deterministic scoring ----------
    vectors = [
        ([0] * 21, (0, 0, 0), "all zeros"),
        ([3] * 21, (42, 42, 42), "all threes"),
        (([0, 0, 2] + [0] * 18), (4, 0, 0), "only question 3 = 2"),
        (([0, 1] + [0] * 19), (0, 2, 0), "only question 2 = 1"),
        (([3] + [0] * 20), (0, 0, 6), "only question 1 = 3"),
    ]
    for answers, expected, label in vectors:
        status, body = submit_assessment(case_id, answers)
        check(status == 200 and
              (body["depressionScore"], body["anxietyScore"], body["stressScore"]) == expected,
              f"DASS-21 {label} -> {expected} (got {status} {body})")

    sample_answers = [0, 1, 2, 3, 0, 1, 2, 0, 1, 2, 3, 0, 1, 2, 0, 1, 2, 3, 0, 1, 2]
    status, body = submit_assessment(case_id, sample_answers)
    check(status == 200 and
          (body["depressionScore"], body["anxietyScore"], body["stressScore"]) == (20, 16, 18),
          "DASS-21 spec sample -> (20, 16, 18)")
    stored_answers = json.loads(mysql(f"SELECT answers FROM assessment WHERE case_id = '{case_id}'"))
    check(stored_answers == sample_answers, "assessment answers are stored in original question order")
    check(mysql(f"SELECT COUNT(*) FROM assessment WHERE case_id = '{case_id}'") == "1",
          "assessment is unique per case")

    invalid_answers = {
        "20 answers": [0] * 20,
        "answer -1": [-1] + [0] * 20,
        "answer 4": [4] + [0] * 20,
        "string answer": ["1"] + [0] * 20,
        "decimal answer": [1.5] + [0] * 20,
    }
    for label, answers in invalid_answers.items():
        status, _ = submit_assessment(case_id, answers)
        check(status == 400, f"invalid assessment ({label}) -> 400 (got {status})")
    check(json.loads(mysql(f"SELECT answers FROM assessment WHERE case_id = '{case_id}'")) == sample_answers,
          "invalid submissions did not modify the stored assessment")

    status, aggregate = request_json("get", f"/cases/{case_id}")
    check(status == 200 and aggregate["assessment"] == {
        "depressionScore": 20, "anxietyScore": 16, "stressScore": 18,
    }, "aggregate returns the stored DASS-21 scores")
    check(aggregate["readyForReport"] is True,
          "readyForReport=true once analysis and assessment both exist")

    # ---------- D: OpenCV determinism and boundaries ----------
    status, direct = image_json("post", "/analyze",
                                files={"file": ("geometry.png", geometry_png, "image/png")})
    check(status == 200, "POST /analyze returns 200 for a valid drawing")
    required = {
        "width", "height", "foregroundRatio", "bboxWidthRatio", "bboxHeightRatio",
        "centerX", "centerY", "leftRatio", "centerRatio", "rightRatio",
        "upperRatio", "middleRatio", "lowerRatio", "edgeDensity",
        "connectedComponentCount",
    }
    check(set(direct) == required, "image service returns exactly the required metrics")
    status, direct_again = image_json("post", "/analyze",
                                      files={"file": ("geometry.png", geometry_png, "image/png")})
    check(status == 200 and direct_again == direct, "repeated /analyze results are identical")
    check(approx(direct["leftRatio"] + direct["centerRatio"] + direct["rightRatio"], 1.0),
          "horizontal zone ratios sum to 1")
    check(approx(direct["upperRatio"] + direct["middleRatio"] + direct["lowerRatio"], 1.0),
          "vertical zone ratios sum to 1")
    check(all(0.0 <= direct[key] <= 1.0 for key in required - {"width", "height", "connectedComponentCount"}),
          "all ratio metrics are within [0,1]")
    check(direct["bboxWidthRatio"] > 0 and direct["bboxHeightRatio"] > 0, "bbox ratios are positive")

    status, left_metrics = image_json("post", "/analyze",
                                      files={"file": ("left.png", left_png, "image/png")})
    check(status == 200 and left_metrics["centerX"] < 0.5,
          "left-half drawing has centerX < 0.5 (no bbox re-centering)")
    check(left_metrics["leftRatio"] > left_metrics["rightRatio"],
          "left-half drawing has leftRatio > rightRatio")

    status, alpha_expected = image_json("post", "/analyze",
                                       files={"file": ("white.png", alpha_reference_png, "image/png")})
    check(status == 200, "white-background reference drawing is accepted")
    status, alpha_actual = image_json("post", "/analyze",
                                     files={"file": ("transparent.png", alpha_drawing_png, "image/png")})
    check(status == 200 and alpha_actual == alpha_expected,
          "transparent PNG has the same metrics as its white-background equivalent")
    _, alpha_case = create_subject_case()
    status, alpha_upload = upload(alpha_case, "transparent.png", alpha_drawing_png, "image/png")
    check(status == 201 and alpha_upload["analysisReady"] is True,
          "transparent drawing is analyzed through the Java -> FastAPI chain")
    check(approx(alpha_upload["analysis"]["foregroundRatio"], 0.0625)
          and approx(alpha_upload["analysis"]["centerX"], 0.375),
          "transparent drawing statistics describe visible strokes rather than invisible RGB")
    status, alpha_aggregate = request_json("get", f"/cases/{alpha_case}")
    check(status == 200 and approx(alpha_aggregate["artworkAnalysis"]["foregroundRatio"], 0.0625),
          "correct transparent drawing statistics are persisted and queryable")

    for label, payload, filename in [
        ("blank white image", blank_png, "blank.png"),
        ("fully transparent blank image", transparent_blank_png, "transparent-blank.png"),
        ("corrupt file", corrupt, "corrupt.png"),
        ("128x128 image", small_png, "small.png"),
        ("over 20M pixels", huge_pixels_png, "huge.png"),
        ("over 10 MiB", oversized, "oversized.png"),
    ]:
        status, body = image_json("post", "/analyze",
                                  files={"file": (filename, payload, "image/png")})
        check(status == 422, f"/analyze rejects {label} with 422 (got {status}: {body})")

    # ---------- E1: image service outage and retry ----------
    _, outage_case = create_subject_case()
    stop_fastapi()
    check(not fastapi_port_open(), "image service stopped for failure test")
    status, failed_upload = upload(outage_case, "geometry.png", geometry_png, "image/png")
    check(status == 201 and failed_upload["analysisReady"] is False,
          "upload while image service is down -> 201 with analysisReady=false")
    check(failed_upload["analysis"] is None and failed_upload["analysisError"],
          "failed upload returns analysis=null and an explicit analysisError")
    outage_artwork = failed_upload["artworkId"]
    outage_key = mysql(f"SELECT storage_key FROM artwork WHERE id = '{outage_artwork}'")
    check((DATA_ROOT / outage_key).is_file(), "artwork file is kept when analysis fails")
    check(mysql(f"SELECT COUNT(*) FROM artwork_analysis WHERE artwork_id = '{outage_artwork}'") == "0",
          "no fabricated artwork_analysis after failure")
    status, aggregate = request_json("get", f"/cases/{outage_case}")
    check(aggregate["artwork"] is not None and aggregate["artworkAnalysis"] is None,
          "aggregate shows artwork without analysis after failure")
    status, _ = request_json("post", f"/artworks/{outage_artwork}/analysis")
    check(status == 502, f"retry while image service is down -> 502 (got {status})")

    start_fastapi()
    status, retried = request_json("post", f"/artworks/{outage_artwork}/analysis")
    check(status == 200 and retried["analysisReady"] is True and retried["analysis"] is not None,
          "retry after FastAPI restart persists a real analysis")
    check(mysql(f"SELECT COUNT(*) FROM artwork_analysis WHERE artwork_id = '{outage_artwork}'") == "1",
          "retried analysis stored exactly once")
    status, aggregate = request_json("get", f"/cases/{outage_case}")
    check(aggregate["artworkAnalysis"] is not None, "aggregate includes the retried analysis")

    stop_fastapi()
    status, cached = request_json("post", f"/artworks/{outage_artwork}/analysis")
    check(status == 200 and cached["analysis"] is not None,
          "existing analysis is returned without recalculating while FastAPI is down")
    check(fastapi_process is None, "cached retry did not require the image service")

    # ---------- E2: overwrite while image service is down ----------
    old_key = mysql(f"SELECT storage_key FROM artwork WHERE id = '{outage_artwork}'")
    old_path = DATA_ROOT / old_key
    status, overwritten = upload(outage_case, "alternative.jpg", alternative_jpeg, "image/jpeg")
    check(status == 200, f"overwriting existing artwork -> 200 (got {status})")
    check(overwritten["artworkId"] == outage_artwork, "overwrite keeps the original artwork id")
    check(overwritten["analysisReady"] is False and overwritten["analysis"] is None,
          "overwrite while service is down reports analysisReady=false")
    check(overwritten["contentType"] == "image/jpeg", "overwrite updates content metadata")
    new_key = mysql(f"SELECT storage_key FROM artwork WHERE id = '{outage_artwork}'")
    check(new_key.endswith(".jpg"), "storage key extension follows the new PNG/JPEG type")
    check((DATA_ROOT / new_key).is_file(), "new artwork file exists on disk")
    check(file_sha256(DATA_ROOT / new_key) == hashlib.sha256(alternative_jpeg).hexdigest(),
          "on-disk file content corresponds to the new image")
    check(not old_path.exists(), "old file was cleaned up after successful replacement")
    check(mysql(f"SELECT COUNT(*) FROM artwork WHERE case_id = '{outage_case}'") == "1",
          "overwrite did not create a second artwork row")
    check(mysql(f"SELECT COUNT(*) FROM artwork_analysis WHERE artwork_id = '{outage_artwork}'") == "0",
          "old analysis was invalidated by the overwrite")
    status, aggregate = request_json("get", f"/cases/{outage_case}")
    check(aggregate["artwork"]["contentType"] == "image/jpeg" and aggregate["artworkAnalysis"] is None,
          "aggregate matches the new artwork and has no stale analysis")

    start_fastapi()
    status, new_analysis = request_json("post", f"/artworks/{outage_artwork}/analysis")
    check(status == 200 and new_analysis["analysis"] is not None,
          "retry for the replaced image succeeds")
    status, direct_alt = image_json("post", "/analyze",
                                    files={"file": ("alternative.jpg", alternative_jpeg, "image/jpeg")})
    check(status == 200, "direct analysis of the replacement image succeeds")
    for key, value in direct_alt.items():
        check(approx(new_analysis["analysis"][key], value, 1e-9),
              f"replacement analysis matches direct computation for {key}")
    check(mysql(f"SELECT COUNT(*) FROM artwork_analysis WHERE artwork_id = '{outage_artwork}'") == "1",
          "only one analysis row exists for the replaced image")
    check(mysql(
        f"SELECT storage_key FROM artwork WHERE id = '{outage_artwork}'") == new_key,
        "artwork metadata still points to the replacement file")

    # ---------- E3: blank image passes basic validation but fails analysis ----------
    _, blank_case = create_subject_case()
    status, blank_upload = upload(blank_case, "blank.png", blank_png, "image/png")
    check(status == 201 and blank_upload["analysisReady"] is False,
          "blank image upload -> 201 with analysisReady=false")
    check(blank_upload["analysis"] is None and blank_upload["analysisError"],
          "blank image returns an explicit analysis error")
    blank_artwork = blank_upload["artworkId"]
    check((DATA_ROOT / mysql(
        f"SELECT storage_key FROM artwork WHERE id = '{blank_artwork}'")).is_file(),
        "blank image file is still preserved")
    check(mysql(f"SELECT COUNT(*) FROM artwork_analysis WHERE artwork_id = '{blank_artwork}'") == "0",
          "blank image did not produce a fabricated analysis")

    status, transparent_upload = upload(
        blank_case, "transparent-blank.png", transparent_blank_png, "image/png")
    check(status == 200 and transparent_upload["artworkId"] == blank_artwork
          and transparent_upload["analysisReady"] is False,
          "fully transparent replacement preserves the artwork ID but does not fabricate analysis")
    check(transparent_upload["analysis"] is None and transparent_upload["analysisError"],
          "fully transparent replacement returns an explicit analysis error")
    check(mysql(f"SELECT COUNT(*) FROM artwork_analysis WHERE artwork_id = '{blank_artwork}'") == "0",
          "fully transparent image has no persisted artwork_analysis")

    # ---------- E4: invalid replacements leave the old artwork intact ----------
    metadata_before = mysql(
        f"SELECT storage_key, content_type, file_size FROM artwork WHERE id = '{outage_artwork}'")
    analysis_before = mysql(
        f"SELECT width, height, center_x, center_y FROM artwork_analysis WHERE artwork_id = '{outage_artwork}'")
    hash_before = file_sha256(DATA_ROOT / new_key)
    stop_fastapi()
    invalid_files = [
        ("128x128 PNG", "small.png", small_png, "image/png"),
        ("over 20M pixels", "huge.png", huge_pixels_png, "image/png"),
        ("corrupt file", "corrupt.png", corrupt, "image/png"),
        ("over 10 MiB", "oversized.png", oversized, "image/png"),
    ]
    for label, filename, payload, content_type in invalid_files:
        status, body = upload(outage_case, filename, payload, content_type)
        check(status == 400, f"invalid replacement ({label}) -> 400 (got {status}: {body})")
    check(mysql(f"SELECT storage_key, content_type, file_size FROM artwork WHERE id = '{outage_artwork}'")
          == metadata_before, "invalid replacements left artwork metadata unchanged")
    check(file_sha256(DATA_ROOT / new_key) == hash_before,
          "invalid replacements left the old file content unchanged")
    check(mysql(
        f"SELECT width, height, center_x, center_y FROM artwork_analysis WHERE artwork_id = '{outage_artwork}'")
          == analysis_before, "invalid replacements left the old analysis unchanged")
    status, aggregate = request_json("get", f"/cases/{outage_case}")
    check(aggregate["artworkAnalysis"] is not None and aggregate["artwork"]["contentType"] == "image/jpeg",
          "old artwork and analysis remain queryable after rejected replacements")
    start_fastapi()

    # ---------- 404 / 400 resource semantics ----------
    unknown = str(uuid.uuid4())
    status, _ = request_json("get", f"/cases/{unknown}")
    check(status == 404, "unknown case -> 404")
    status, _ = request_json("post", f"/subjects/{unknown}/cases")
    check(status == 404, "unknown subject -> 404")
    status, _ = request_json("post", f"/artworks/{unknown}/analysis")
    check(status == 404, "unknown artwork -> 404")
    status, _ = request_json("put", f"/cases/{unknown}/assessment", json={"answers": sample_answers})
    check(status == 404, "assessment for unknown case -> 404")
    status, _ = request_json("get", "/cases/not-a-uuid")
    check(status == 400, "malformed UUID -> 400")
    status, _ = upload(unknown, "geometry.png", geometry_png, "image/png")
    check(status == 404, "artwork upload for unknown case -> 404")
    status, _ = request_json("post", "/artworks/not-a-uuid/analysis")
    check(status == 400, "malformed artwork UUID -> 400")

    # ---------- Report presence blocks later artwork/assessment changes ----------
    _, report_case = create_subject_case()
    mysql(
        "INSERT INTO report (case_id, content, provider, model_id, created_at) "
        f"VALUES ('{report_case}', 'test-only', 'test-provider', 'test-model', NOW())"
    )
    status, _ = upload(report_case, "geometry.png", geometry_png, "image/png")
    check(status == 409, f"artwork change after report exists -> 409 (got {status})")
    status, _ = submit_assessment(report_case, sample_answers)
    check(status == 409, f"assessment change after report exists -> 409 (got {status})")
    check(mysql(f"SELECT COUNT(*) FROM artwork WHERE case_id = '{report_case}'") == "0",
          "rejected report-conflicting upload did not create an artwork")
    check(mysql(f"SELECT COUNT(*) FROM assessment WHERE case_id = '{report_case}'") == "0",
          "rejected report-conflicting assessment was not stored")
    mysql(f"DELETE FROM report WHERE case_id = '{report_case}'")

    print(f"\nAll {passed} checks passed.")


def cleanup() -> None:
    stop_fastapi()
    if fastapi_log.exists():
        content = fastapi_log.read_text(errors="replace")
        if "ERROR" in content or "Traceback" in content:
            print("\n--- FastAPI log (errors) ---")
            print(content[-4000:])
    shutil.rmtree(SAMPLES, ignore_errors=True)


if __name__ == "__main__":
    try:
        main()
    except Exception:
        traceback.print_exc()
        if fastapi_log.exists():
            print("\n--- FastAPI log ---")
            print(fastapi_log.read_text(errors="replace")[-6000:])
        sys.exit(1)
    finally:
        cleanup()
