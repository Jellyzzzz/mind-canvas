"""FastAPI entry point for the Mind Canvas image analysis service."""

from fastapi import FastAPI, File, HTTPException, UploadFile
from fastapi.responses import JSONResponse

from app.analyzer import MAX_FILE_BYTES, ImageRejected, analyze_image

app = FastAPI(title="Mind Canvas Image Service", version="1.0.0")


@app.get("/health")
def health() -> dict:
    return {"status": "ok", "service": "image-service"}


@app.post("/analyze")
async def analyze(file: UploadFile = File(...)):
    # Read at most one byte past the limit; never buffer an unbounded upload.
    data = await file.read(MAX_FILE_BYTES + 1)
    try:
        return analyze_image(data)
    except ImageRejected as exc:
        raise HTTPException(
            status_code=422,
            detail=f"{exc.code}: {exc.message}",
        ) from exc


@app.exception_handler(Exception)
async def unhandled_exception_handler(_request, exc: Exception) -> JSONResponse:
    # Keep unexpected failures clearly distinct from business input errors.
    return JSONResponse(
        status_code=500,
        content={"detail": f"INTERNAL_ERROR: {type(exc).__name__}"},
    )
