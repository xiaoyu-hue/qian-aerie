# 发布前请将基础镜像标签替换为 docker inspect 得到的真实摘要（固定 digest 防漂移）
FROM python:3.12-slim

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
