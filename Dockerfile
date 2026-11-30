# 后端镜像：多阶段构建，最终只带 JRE + jar
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# 国内服务器拉依赖慢，走阿里云镜像
COPY deploy/maven-settings.xml /root/.m2/settings.xml

# 先只拷 pom，依赖层可以缓存
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app

# 头像上传目录，容器里固定在这里，由 compose 挂卷
ENV UPLOAD_DIR=/app/uploads
RUN mkdir -p /app/uploads

COPY --from=build /build/target/*.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "/app/app.jar"]
