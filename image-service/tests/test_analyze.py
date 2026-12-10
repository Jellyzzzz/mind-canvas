"""Tests for the fixed OpenCV analysis pipeline (SPEC section 8)."""

from __future__ import annotations

import io

import pytest
from fastapi.testclient import TestClient
from PIL import Image, ImageDraw

from app.main import app

client = TestClient(app)

REQUIRED_METRICS = (
    "width",
    "height",
    "foregroundRatio",
    "bboxWidthRatio",
    "bboxHeightRatio",
    "centerX",
    "centerY",
    "leftRatio",
    "centerRatio",
    "rightRatio",
    "upperRatio",
    "middleRatio",
    "lowerRatio",
    "edgeDensity",
    "connectedComponentCount",
)


def png_bytes(image: Image.Image) -> bytes:
    buffer = io.BytesIO()
    image.save(buffer, format="PNG")
    return buffer.getvalue()


def geometry_image(width: int = 1024, height: int = 768) -> Image.Image:
    """Synthetic white canvas with black house/tree/person-like geometry."""
    image = Image.new("RGB", (width, height), "white")
    draw = ImageDraw.Draw(image)
    draw.rectangle((320, 300, 620, 560), outline="black", width=8)  # house body
    draw.polygon([(290, 300), (470, 180), (650, 300)], outline="black", width=8)
    draw.rectangle((430, 440, 510, 560), outline="black", width=6)  # door
    draw.rectangle((530, 350, 590, 410), outline="black", width=6)  # window
    draw.line((150, 600, 150, 330), fill="black", width=10)  # tree trunk
    draw.ellipse((70, 180, 230, 360), outline="black", width=8)  # crown
    draw.ellipse((780, 240, 850, 310), outline="black", width=8)  # head
    draw.line((815, 310, 815, 480), fill="black", width=8)  # body
    draw.line((815, 480, 770, 590), fill="black", width=8)
    draw.line((815, 480, 860, 590), fill="black", width=8)
    draw.line((815, 360, 750, 430), fill="black", width=8)
    draw.line((815, 360, 880, 430), fill="black", width=8)
    return image


def left_half_image() -> Image.Image:
    image = Image.new("RGB", (1024, 768), "white")
    draw = ImageDraw.Draw(image)
    draw.rectangle((80, 250, 380, 560), outline="black", width=10)
    draw.line((60, 620, 420, 620), fill="black", width=10)
    draw.ellipse((120, 120, 240, 240), outline="black", width=10)
    return image


def post_image(name: str, data: bytes, content_type: str = "image/png"):
    return client.post("/analyze", files={"file": (name, data, content_type)})


def test_health() -> None:
    response = client.get("/health")
    assert response.status_code == 200
    assert response.json()["status"] == "ok"


def test_valid_geometry_returns_all_metrics() -> None:
    data = png_bytes(geometry_image())
    response = post_image("drawing.png", data)
    assert response.status_code == 200, response.text
    metrics = response.json()

    assert set(metrics) == set(REQUIRED_METRICS)
    assert metrics["width"] == 1024
    assert metrics["height"] == 768
    assert 0 < metrics["foregroundRatio"] < 1
    assert metrics["bboxWidthRatio"] > 0
    assert metrics["bboxHeightRatio"] > 0
    assert metrics["connectedComponentCount"] >= 1
    for key in REQUIRED_METRICS[2:-1]:
        assert 0.0 <= metrics[key] <= 1.0, key
    assert metrics["leftRatio"] + metrics["centerRatio"] + metrics["rightRatio"] == pytest.approx(1.0)
    assert metrics["upperRatio"] + metrics["middleRatio"] + metrics["lowerRatio"] == pytest.approx(1.0)


def test_analysis_is_deterministic() -> None:
    data = png_bytes(geometry_image())
    first = post_image("drawing.png", data)
    second = post_image("drawing.png", data)
    assert first.status_code == 200
    assert second.status_code == 200
    assert first.json() == second.json()


def test_left_half_drawing_has_center_x_below_half() -> None:
    response = post_image("left.png", png_bytes(left_half_image()))
    assert response.status_code == 200, response.text
    metrics = response.json()
    assert metrics["centerX"] < 0.5
    assert metrics["leftRatio"] > metrics["rightRatio"]
    assert metrics["bboxWidthRatio"] < 0.6


def test_large_image_is_scaled_keeping_aspect_ratio() -> None:
    image = geometry_image(2048, 1536)
    response = post_image("large.png", png_bytes(image))
    assert response.status_code == 200, response.text
    metrics = response.json()
    assert max(metrics["width"], metrics["height"]) == 1024
    assert metrics["width"] == 1024
    assert metrics["height"] == 768


def test_blank_white_image_is_rejected() -> None:
    data = png_bytes(Image.new("RGB", (512, 512), "white"))
    response = post_image("blank.png", data)
    assert response.status_code == 422
    assert "NO_FOREGROUND" in response.json()["detail"]


def test_transparent_rgba_matches_the_same_drawing_on_white() -> None:
    opaque = Image.new("RGB", (512, 512), "white")
    ImageDraw.Draw(opaque).rectangle((128, 128, 255, 255), fill="black")
    transparent = Image.new("RGBA", opaque.size, (0, 0, 0, 0))
    ImageDraw.Draw(transparent).rectangle((128, 128, 255, 255), fill=(0, 0, 0, 255))

    expected = post_image("white.png", png_bytes(opaque))
    actual = post_image("transparent.png", png_bytes(transparent))
    assert expected.status_code == actual.status_code == 200
    assert actual.json() == expected.json()
    assert actual.json()["foregroundRatio"] == pytest.approx(0.0625)
    assert actual.json()["centerX"] == pytest.approx(0.375)


def test_palette_transparency_matches_the_same_drawing_on_white() -> None:
    opaque = Image.new("RGB", (512, 512), "white")
    ImageDraw.Draw(opaque).rectangle((128, 128, 255, 255), fill="black")
    palette = Image.new("P", opaque.size, 0)
    # Both palette entries contain black RGB; only index 0 is invisible.
    palette.putpalette([0, 0, 0] * 256)
    palette.info["transparency"] = 0
    ImageDraw.Draw(palette).rectangle((128, 128, 255, 255), fill=1)

    expected = post_image("white.png", png_bytes(opaque))
    actual = post_image("palette.png", png_bytes(palette))
    assert expected.status_code == actual.status_code == 200
    assert actual.json() == expected.json()


def test_fully_transparent_blank_image_is_rejected() -> None:
    image = Image.new("RGBA", (512, 512), (0, 0, 0, 0))
    response = post_image("transparent-blank.png", png_bytes(image))
    assert response.status_code == 422
    assert "NO_FOREGROUND" in response.json()["detail"]


def test_tiny_image_is_rejected() -> None:
    data = png_bytes(Image.new("RGB", (128, 128), "white"))
    response = post_image("tiny.png", data)
    assert response.status_code == 422
    assert "IMAGE_TOO_SMALL" in response.json()["detail"]


def test_too_many_pixels_is_rejected_from_header() -> None:
    data = png_bytes(Image.new("RGB", (6000, 4000), "white"))
    response = post_image("huge.png", data)
    assert response.status_code == 422
    assert "TOO_MANY_PIXELS" in response.json()["detail"]


def test_corrupt_and_non_image_files_are_rejected() -> None:
    for payload in (b"not an image", b"", Image.new("RGB", (512, 512)).tobytes()):
        response = post_image("bad.bin", payload)
        assert response.status_code == 422
        detail = response.json()["detail"]
        assert "DECODE_FAILED" in detail or "EMPTY_FILE" in detail


def test_uncompressed_upload_above_file_limit_is_rejected() -> None:
    response = post_image("huge.bin", b"\x00" * (10 * 1024 * 1024 + 1))
    assert response.status_code == 422
    assert "FILE_TOO_LARGE" in response.json()["detail"]


def test_gif_is_rejected() -> None:
    buffer = io.BytesIO()
    Image.new("RGB", (512, 512), "white").save(buffer, format="GIF")
    response = post_image("drawing.gif", buffer.getvalue())
    assert response.status_code == 422
    assert "UNSUPPORTED_FORMAT" in response.json()["detail"]


def test_animated_png_is_rejected() -> None:
    frame_one = Image.new("RGBA", (512, 512), "white")
    frame_two = Image.new("RGBA", (512, 512), "white")
    ImageDraw.Draw(frame_two).rectangle((100, 100, 400, 400), fill="black")
    buffer = io.BytesIO()
    frame_one.save(
        buffer,
        format="PNG",
        save_all=True,
        append_images=[frame_two],
        duration=100,
        loop=0,
    )
    data = buffer.getvalue()
    if Image.open(io.BytesIO(data)).n_frames <= 1:  # pragma: no cover - Pillow build dependent
        pytest.skip("Pillow build cannot produce animated PNG")
    response = post_image("animated.png", data)
    assert response.status_code == 422
    assert "ANIMATED_IMAGE" in response.json()["detail"]


def test_spec_example_answers_and_metrics_are_not_fabricated() -> None:
    # Guard against accidental hard-coded sample values from the spec.
    metrics = post_image("drawing.png", png_bytes(geometry_image())).json()
    assert metrics["foregroundRatio"] != 0.18
    assert metrics["centerX"] != 0.31
