# 基础镜像固定到多架构索引摘要（python:3.12-slim，2027-01-01 查询 Docker Hub），避免标签漂移
FROM python:3.12-slim@sha256:df5f432ededef71dda688441d1e57f631b2427541ac6cce5cf65da41745d3f76

ENV PYTHONUNBUFFERED=1 \
    PYTHONDONTWRITEBYTECODE=1 \
    PIP_NO_CACHE_DIR=1 \
    TZ=Asia/Shanghai

WORKDIR /app

COPY requirements.lock /app/requirements.lock
RUN pip install --no-cache-dir -r /app/requirements.lock

COPY aerie /app/aerie

RUN useradd --system --uid 1000 --create-home --shell /usr/sbin/nologin aerie \
    && mkdir -p /data/blob /data/logs \
    && chown -R aerie:aerie /app /data

USER aerie

EXPOSE 8000

CMD ["uvicorn", "aerie.main:app", "--host", "0.0.0.0", "--port", "8000"]
