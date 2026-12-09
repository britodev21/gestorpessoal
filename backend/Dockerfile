# Backend do Gestor Pessoal: compila com o Maven Wrapper e roda num JRE 21 sem privilégios (docs/architecture.md §9).
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
# A VPS é dividida com outros projetos: o Maven compila com pouca memória.
ENV MAVEN_OPTS="-Xmx384m -XX:+UseSerialGC"
COPY .mvn .mvn
COPY mvnw pom.xml ./
# O mvnw vem do Windows sem permissão de execução.
RUN chmod +x mvnw && ./mvnw -q -B dependency:go-offline
COPY src src
RUN ./mvnw -q -B -DskipTests package && cp target/gestorpessoal-*.jar app.jar

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 --home-dir /app gestor
WORKDIR /app
COPY --from=build /src/app.jar app.jar
USER gestor
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-XX:+UseSerialGC", "-jar", "/app/app.jar"]
