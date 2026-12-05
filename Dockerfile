FROM maven:3.9.9-eclipse-temurin-21@sha256:3a4ab3276a087bf276f79cae96b1af04f53731bec53fb2e651aca79e4b10211e AS build

WORKDIR /workspace

COPY pom.xml .

COPY src ./src
COPY tests ./tests
COPY data ./data
RUN mvn -B -Dmaven.artifact.threads=10 package

FROM eclipse-temurin:21.0.7_6-jre-jammy@sha256:c4e6542e774de504da9b4729ff8d761287c965c1d788528ca78da30024efdb23

WORKDIR /app

COPY --from=build /workspace/target/bond-engine.jar /app/bond-engine.jar
COPY --from=build /workspace/data/sample_bonds.csv /workspace/data/market_data.csv /workspace/data/demand_observations.csv /workspace/data/holidays.csv /app/data/
RUN mkdir -p /app/output && chown 10001:10001 /app/output

EXPOSE 8080
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/bond-engine.jar"]
