# Base image pinned by digest (B-15). Update: docker pull python:3.13-slim, copy the new digest, rebuild and run the tests.
FROM python:3.13-slim@sha256:168d3a5d10f2152f8e8d77b6843ac82c22a846cfefeef7afdf9aa630404e82a7

ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1 PIP_NO_CACHE_DIR=1
WORKDIR /srv

# Dependencies come from the hashed lock file (B-15): pip refuses anything whose hash differs.
# Regenerate: see requirements.lock header / README (pip-compile --generate-hashes).
COPY requirements.lock ./
RUN pip install --require-hashes -r requirements.lock
COPY pyproject.toml ./
COPY app ./app
RUN pip install --no-deps .

COPY alembic.ini ./
COPY migrations ./migrations

RUN useradd --system --uid 10001 lokey && mkdir -p /data/blobs && chown -R lokey /data
USER lokey

# Blobs live on the volume mounted at /data (server: /data/blobs). DB password and secret key come from
# POSTGRES_PASSWORD and LOKEY_SECRET_KEY at run time; nothing secret is baked into the image.
ENV LOKEY_BLOB_DIR=/data/blobs
EXPOSE 8080
CMD ["sh", "-c", "alembic upgrade head && exec uvicorn app.main:app --host 0.0.0.0 --port 8080 --proxy-headers --no-server-header --no-access-log"]
