# 阶段 4 发布前将标签替换为 docker inspect 得到的真实镜像摘要
FROM python:3.12-slim

ENV PYTHONUNBUFFERED=1 \
    PYTHONDONTWRITEBYTECODE=1 \
    PIP_NO_CACHE_DIR=1 \
    TZ=Asia/Shanghai

WORKDIR /app

COPY requirements.lock /app/requirements.lock
RUN pip install --no-cache-dir -r /app/requirements.lock

COPY aerie /app/aerie

RUN mkdir -p /data/blob /data/logs

EXPOSE 8000

CMD ["uvicorn", "aerie.main:app", "--host", "0.0.0.0", "--port", "8000"]
