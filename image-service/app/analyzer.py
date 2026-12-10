"""Image validation and fixed OpenCV feature extraction.

All rules in this module implement section 8 of docs/SPEC/system-design.md.
The image service is stateless: it never stores the uploaded image, never
touches MySQL and never calls an LLM.
"""

from __future__ import annotations

import io

import cv2
import numpy as np
from PIL import Image, ImageOps, UnidentifiedImageError

MAX_FILE_BYTES = 10 * 1024 * 1024
MAX_PIXELS = 20_000_000
MIN_DIMENSION = 256
MAX_LONG_EDGE = 1024
MIN_FOREGROUND_RATIO = 0.0005
NOISE_AREA_FACTOR = 0.00001
ALLOWED_FORMATS = ("JPEG", "PNG")


class ImageRejected(Exception):
    """Raised when the input cannot produce trustworthy visual metrics."""

    def __init__(self, code: str, message: str) -> None:
        super().__init__(message)
        self.code = code
        self.message = message


def _reject(code: str, message: str) -> None:
    raise ImageRejected(code, message)


def decode_image(data: bytes) -> tuple[np.ndarray, str]:
    """Validate the upload and return an RGB array plus the real format.

    Validation order: byte size -> decodable header -> actual format ->
    dimensions/pixel budget -> animation -> full decode -> EXIF orientation.
    """

    if not data:
        _reject("EMPTY_FILE", "上传文件为空")
    if len(data) > MAX_FILE_BYTES:
        _reject("FILE_TOO_LARGE", f"文件超过 {MAX_FILE_BYTES // (1024 * 1024)} MiB 上限")

    try:
        with Image.open(io.BytesIO(data)) as probe:
            image_format = (probe.format or "").upper()
            if image_format not in ALLOWED_FORMATS:
                _reject("UNSUPPORTED_FORMAT", "仅接受 JPEG 或 PNG 图片")

            width, height = probe.size
            if width < MIN_DIMENSION or height < MIN_DIMENSION:
                _reject("IMAGE_TOO_SMALL", f"图片宽高均不得小于 {MIN_DIMENSION} px")
            if width * height > MAX_PIXELS:
                _reject("TOO_MANY_PIXELS", "图片像素总数超过 2000 万上限")
            if getattr(probe, "is_animated", False) or getattr(probe, "n_frames", 1) > 1:
                _reject("ANIMATED_IMAGE", "不接受动图")

            probe.load()
            # EXIF orientation is applied before any metric is computed.
            oriented = ImageOps.exif_transpose(probe)
            # Invisible RGB values must not become foreground when alpha is lost.
            # This also handles palette PNGs with a tRNS transparency entry.
            if "A" in oriented.getbands() or "transparency" in oriented.info:
                rgba = oriented.convert("RGBA")
                paper = Image.new("RGBA", rgba.size, (255, 255, 255, 255))
                oriented = Image.alpha_composite(paper, rgba)
            rgb = np.asarray(oriented.convert("RGB"))
    except ImageRejected:
        raise
    except (UnidentifiedImageError, Image.DecompressionBombError, OSError, ValueError, SyntaxError) as exc:
        _reject("DECODE_FAILED", f"图片无法解码: {exc}")

    if rgb.ndim != 3 or rgb.shape[2] != 3 or rgb.size == 0:
        _reject("DECODE_FAILED", "图片无法解码")
    return rgb, image_format


def _resize_to_limit(rgb: np.ndarray) -> np.ndarray:
    height, width = rgb.shape[:2]
    long_edge = max(width, height)
    if long_edge <= MAX_LONG_EDGE:
        return rgb
    scale = MAX_LONG_EDGE / long_edge
    new_width = max(1, int(round(width * scale)))
    new_height = max(1, int(round(height * scale)))
    # Keep the long edge exactly at the limit even after rounding.
    if width >= height:
        new_width = MAX_LONG_EDGE
    else:
        new_height = MAX_LONG_EDGE
    return cv2.resize(rgb, (new_width, new_height), interpolation=cv2.INTER_AREA)


def _binary_mask(gray: np.ndarray) -> tuple[np.ndarray, int]:
    blurred = cv2.GaussianBlur(gray, (3, 3), 0)
    _, binary = cv2.threshold(
        blurred, 0, 255, cv2.THRESH_BINARY_INV | cv2.THRESH_OTSU
    )

    height, width = binary.shape
    min_area = max(4, round(width * height * NOISE_AREA_FACTOR))
    count, labels, stats, _ = cv2.connectedComponentsWithStats(binary, connectivity=8)

    keep = np.zeros(count, dtype=bool)
    for label in range(1, count):
        if stats[label, cv2.CC_STAT_AREA] >= min_area:
            keep[label] = True
    kept_components = int(np.count_nonzero(keep))
    if kept_components == 0:
        _reject("NO_FOREGROUND", "图像中没有可分析的有效笔画")

    mask = (keep[labels]).astype(np.uint8) * 255
    return mask, kept_components


def _metrics_from_mask(mask: np.ndarray, kept_components: int) -> dict:
    height, width = mask.shape
    ys, xs = np.nonzero(mask)
    total_foreground = int(xs.size)
    if total_foreground == 0:
        _reject("NO_FOREGROUND", "图像中没有可分析的有效笔画")

    total_pixels = width * height
    foreground_ratio = total_foreground / total_pixels
    if foreground_ratio < MIN_FOREGROUND_RATIO:
        _reject("TOO_LITTLE_FOREGROUND", "图像前景像素过少，无法形成可靠统计")

    # Integer zone assignment: floor(3*x/W) and floor(3*y/H), 0/1/2.
    horizontal_zone = (3 * xs) // width
    vertical_zone = (3 * ys) // height
    left = int(np.count_nonzero(horizontal_zone == 0))
    center = int(np.count_nonzero(horizontal_zone == 1))
    right = int(np.count_nonzero(horizontal_zone == 2))
    upper = int(np.count_nonzero(vertical_zone == 0))
    middle = int(np.count_nonzero(vertical_zone == 1))
    lower = int(np.count_nonzero(vertical_zone == 2))

    min_x, max_x = int(xs.min()), int(xs.max())
    min_y, max_y = int(ys.min()), int(ys.max())

    center_x = float(np.mean((xs.astype(np.float64) + 0.5) / width))
    center_y = float(np.mean((ys.astype(np.float64) + 0.5) / height))

    # Canny is applied to the denoised binary mask, never the raw photo.
    edges = cv2.Canny(mask, 50, 150)
    edge_density = int(np.count_nonzero(edges)) / total_pixels

    metrics = {
        "width": width,
        "height": height,
        "foregroundRatio": float(foreground_ratio),
        "bboxWidthRatio": (max_x - min_x + 1) / width,
        "bboxHeightRatio": (max_y - min_y + 1) / height,
        "centerX": center_x,
        "centerY": center_y,
        "leftRatio": left / total_foreground,
        "centerRatio": center / total_foreground,
        "rightRatio": right / total_foreground,
        "upperRatio": upper / total_foreground,
        "middleRatio": middle / total_foreground,
        "lowerRatio": lower / total_foreground,
        "edgeDensity": float(edge_density),
        "connectedComponentCount": kept_components,
    }
    _check_metrics(metrics)
    return metrics


def _check_metrics(metrics: dict) -> None:
    """Defensive invariant checks; a failure is a server bug, not user input."""

    ratio_keys = (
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
    )
    for key in ratio_keys:
        value = metrics[key]
        if not np.isfinite(value) or value < 0.0 or value > 1.0:
            raise RuntimeError(f"metric {key} out of range: {value}")
    horizontal = metrics["leftRatio"] + metrics["centerRatio"] + metrics["rightRatio"]
    vertical = metrics["upperRatio"] + metrics["middleRatio"] + metrics["lowerRatio"]
    if abs(horizontal - 1.0) > 1e-9 or abs(vertical - 1.0) > 1e-9:
        raise RuntimeError("zone ratios do not sum to 1")
    if metrics["bboxWidthRatio"] <= 0 or metrics["bboxHeightRatio"] <= 0:
        raise RuntimeError("bbox ratios must be positive")


def analyze_image(data: bytes) -> dict:
    """Run the fixed preprocessing pipeline and return all metrics."""

    rgb, _image_format = decode_image(data)
    rgb = _resize_to_limit(rgb)
    height, width = rgb.shape[:2]
    gray = cv2.cvtColor(rgb, cv2.COLOR_RGB2GRAY)
    mask, kept_components = _binary_mask(gray)
    return _metrics_from_mask(mask, kept_components)
