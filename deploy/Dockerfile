# 실행용 이미지: Java 21 런타임만 포함
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY *.jar app.jar
ENTRYPOINT ["java", "-Duser.timezone=Asia/Seoul", "-jar", "app.jar"]