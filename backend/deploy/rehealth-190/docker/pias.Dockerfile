FROM python:3.11.13-slim-bookworm

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PYTHONPATH=/opt/rehealth \
    PIP_NO_CACHE_DIR=1 \
    PIP_INDEX_URL=https://pypi.tuna.tsinghua.edu.cn/simple

RUN groupadd --system rehealth \
    && useradd --system --gid rehealth --home-dir /opt/rehealth rehealth

WORKDIR /opt/rehealth
COPY rehealth-algorithms/requirements.txt ./requirements.txt
RUN pip install --no-cache-dir -r requirements.txt
COPY rehealth-algorithms/api ./api
COPY rehealth-algorithms/healthagent ./healthagent
RUN chown -R rehealth:rehealth /opt/rehealth

USER rehealth
EXPOSE 8010
ENTRYPOINT ["uvicorn", "api.production_main:app", "--host", "0.0.0.0", "--port", "8010", "--no-access-log"]
