FROM eclipse-temurin:17.0.16_8-jre-jammy

RUN sed -i 's|http://archive.ubuntu.com|https://mirrors.tuna.tsinghua.edu.cn|g; s|http://security.ubuntu.com|https://mirrors.tuna.tsinghua.edu.cn|g' /etc/apt/sources.list \
    && apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates curl tzdata \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system rehealth \
    && useradd --system --gid rehealth --home-dir /opt/rehealth rehealth \
    && mkdir -p /opt/rehealth/logs \
    && chown -R rehealth:rehealth /opt/rehealth

WORKDIR /opt/rehealth
COPY artifacts/device-service.jar /opt/rehealth/app.jar
RUN chown rehealth:rehealth /opt/rehealth/app.jar

USER rehealth
EXPOSE 8091
ENTRYPOINT ["java", "-Xms256m", "-Xmx768m", "-Djava.security.egd=file:/dev/urandom", "-jar", "/opt/rehealth/app.jar"]
