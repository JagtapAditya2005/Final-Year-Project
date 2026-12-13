FROM python:3.10-slim

# Prevent Python from writing .pyc, buffer stdout/stderr, and persist Torch cache
ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    DEBIAN_FRONTEND=noninteractive \
    TORCH_HOME=/app/.cache/torch

WORKDIR /app

# Install system dependencies required for OpenCV and MediaPipe
RUN apt-get update && apt-get install -y --no-install-recommends \
    libgl1 \
    libglib2.0-0 \
    libgomp1 \
    curl \
    && rm -rf /var/lib/apt/lists/*

# Install PyTorch CPU first to avoid heavy CUDA wheels
RUN pip install --no-cache-dir torch torchvision --index-url https://download.pytorch.org/whl/cpu

# Copy requirements and install python packages
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

# Pre-download FaceNet (InceptionResnetV1 vggface2) weights into TORCH_HOME so Render startup is fast
RUN mkdir -p /app/.cache/torch && \
    python -c "from facenet_pytorch import InceptionResnetV1; InceptionResnetV1(pretrained='vggface2').eval()"

# Copy application source code and trained models (avoid baking raw face photos)
COPY src/ ./src/
COPY models/ ./models/
COPY tests/ ./tests/
RUN mkdir -p ./dataset

# Create a non-privileged user and switch to it
RUN useradd -u 10001 -m appuser && \
    chown -R appuser:appuser /app
USER appuser

EXPOSE 8001

HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
    CMD sh -c 'curl -f "http://localhost:${PORT:-8001}/health" || exit 1'

CMD ["sh", "-c", "uvicorn src.service_api:app --host 0.0.0.0 --port ${PORT:-8001}"]
