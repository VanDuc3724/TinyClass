FROM postgres:17.11-alpine
RUN apk add --no-cache postgresql17 pgbackrest
