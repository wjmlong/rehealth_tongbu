FROM eclipse-temurin:17.0.16_8-jre-jammy

RUN sed -i 's|http://archive.ubuntu.com|https://mirrors.tuna.tsinghua.edu.cn|g; s|http://security.ubuntu.com|https://mirrors.tuna.tsinghua.edu.cn|g' /etc/apt/sources.list \
    && apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates curl tzdata \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system rehealth \
    && useradd --system --gid rehealth --home-dir /opt/rehealth rehealth \
    && mkdir -p /opt/rehealth/config /opt/rehealth/logs /opt/logs \
    && chown -R rehealth:rehealth /opt/rehealth /opt/logs

WORKDIR /opt/rehealth
COPY artifacts/jeecg-system-cloud-start-3.9.2.jar /opt/rehealth/app.jar
COPY config/application-dev.yml /opt/rehealth/config/application-dev.yml
COPY docker/jeecg-entrypoint.sh /opt/rehealth/entrypoint.sh
RUN chmod 0755 /opt/rehealth/entrypoint.sh && chown -R rehealth:rehealth /opt/rehealth

USER rehealth
EXPOSE 8080
ENTRYPOINT ["/opt/rehealth/entrypoint.sh"]
