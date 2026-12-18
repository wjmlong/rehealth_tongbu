FROM python:3.11.13-slim-bookworm

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1 \
    PIP_INDEX_URL=https://pypi.tuna.tsinghua.edu.cn/simple

RUN groupadd --system rehealth \
    && useradd --system --gid rehealth --home-dir /opt/rehealth rehealth

WORKDIR /opt/rehealth
COPY model-service/requirements.txt ./requirements.txt
RUN pip install --no-cache-dir -r requirements.txt
COPY model-service/app ./app
COPY docker/model-entrypoint.sh /opt/rehealth/entrypoint.sh
RUN chmod 0755 /opt/rehealth/entrypoint.sh && chown -R rehealth:rehealth /opt/rehealth

USER rehealth
EXPOSE 8000
ENTRYPOINT ["/opt/rehealth/entrypoint.sh"]
