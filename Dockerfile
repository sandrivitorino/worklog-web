# Etapa 1: compila com o Maven Wrapper (mesma versao do Maven que o projeto usa)
FROM eclipse-temurin:17-jdk AS build
WORKDIR /src
COPY mvnw pom.xml ./
COPY .mvn .mvn
# Se o arquivo veio do Windows com CRLF, o shell do Linux nao roda o script
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw && ./mvnw -B -q dependency:go-offline
COPY src src
RUN ./mvnw -B -q package -DskipTests && cp target/*.jar /app.jar

# Etapa 2: so o JRE e o jar, rodando como usuario sem privilegios
FROM eclipse-temurin:17-jre
RUN useradd --system --uid 10001 --home /app worklog
WORKDIR /app
COPY --from=build /app.jar /app/app.jar
USER worklog
# A hospedagem informa a porta em PORT; o padrao e 8080
ENV PORT=8080
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
