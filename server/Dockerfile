# Imagem do servidor de sincronização.
# Construir a partir da raiz do projeto, depois de "mvnw install":
#   docker build -f server/Dockerfile -t agenda-ia-server .
#   docker run -p 8787:8787 -v agenda-dados:/data agenda-ia-server
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY server/target/agenda-server.jar /app/agenda-server.jar
COPY server/target/lib /app/lib
ENV PORT=8787 AGENDA_DB=/data/agenda-server.db
VOLUME /data
EXPOSE 8787
CMD ["java", "-jar", "/app/agenda-server.jar"]
