FROM python:3.10-slim

# Prevent Python from writing .pyc, buffer stdout/stderr, and persist Torch cache
ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    DEBIAN_FRONTEND=noninteractive \
    TORCH_HOME=/app/.cache/torch

WORKDIR /app

# Install system dependencies required for OpenCV, MediaPipe Tasks (EGL/GLESv2), and TLS certs
RUN apt-get update && apt-get install -y --no-install-recommends \
    libgl1 \
    libegl1 \
    libgles2 \
    libglib2.0-0 \
    libgomp1 \
    libsm6 \
    libxext6 \
    libxrender1 \
    curl \
    && rm -rf /var/lib/apt/lists/*

# Upgrade pip so manylinux wheels resolve without building from source
RUN pip install --no-cache-dir --upgrade pip setuptools wheel

# Install pinned PyTorch CPU wheels compatible with facenet-pytorch (<2.3.0)
RUN pip install --no-cache-dir \
    "numpy>=1.24.0,<2.0.0" \
    "Pillow>=10.2.0,<10.3.0" \
    "torch==2.2.2+cpu" \
    "torchvision==0.17.2+cpu" \
    --index-url https://download.pytorch.org/whl/cpu \
    --extra-index-url https://pypi.org/simple

# Copy requirements and install remaining Python packages using CPU PyTorch already installed
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt --extra-index-url https://download.pytorch.org/whl/cpu

# Pre-download FaceNet (InceptionResnetV1 vggface2) weights into TORCH_HOME so Render startup is fast
RUN mkdir -p /app/.cache/torch && \
    python -c "from facenet_pytorch import InceptionResnetV1; InceptionResnetV1(pretrained='vggface2').eval()"

# Copy application source code and trained models (avoid baking raw face photos)
COPY src/ ./src/
COPY models/ ./models/
COPY tests/ ./tests/
RUN mkdir -p ./dataset && \
    python -c "from src.utils import MediaPipeFaceDetector; d = MediaPipeFaceDetector(); d.close(); print('MediaPipeFaceDetector OK')"

# Create a non-privileged user and switch to it
RUN useradd -u 10001 -m appuser && \
    chown -R appuser:appuser /app
USER appuser

EXPOSE 8001

HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
    CMD sh -c 'curl -f "http://localhost:${PORT:-8001}/health" || exit 1'

CMD ["sh", "-c", "uvicorn src.service_api:app --host 0.0.0.0 --port ${PORT:-8001}"]
