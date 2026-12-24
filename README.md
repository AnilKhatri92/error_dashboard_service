# Error Dashboard & Log File Storage Service

Standalone Spring Boot service for streaming log uploads, local file storage, metadata search, and error summaries. Requires Java 21+ and Maven 3.9+.

## Run locally

From this directory:

```bash
$env:APP_SECURITY_PASSWORD = "use-a-long-unique-password"
mvn spring-boot:run
```

The dashboard is at [http://localhost:8081/](http://localhost:8081/). OpenAPI UI is available at [http://localhost:8081/swagger-ui.html](http://localhost:8081/swagger-ui.html). By default, metadata uses an embedded H2 file database and log content is written under `./data/log-storage`.

Build and run tests with `mvn clean verify`.

## API examples

Upload a `.log`, `.txt`, `.json`, or `.gz` file:

```bash
curl --user admin:$env:APP_SECURITY_PASSWORD -c cookies.txt -F "file=@application.log" http://localhost:8081/api/logs/upload
```

List files (search, paging and sorting are optional):

```bash
curl --user admin:$env:APP_SECURITY_PASSWORD "http://localhost:8081/api/logs?page=0&size=20&search=application&sortBy=errors&direction=desc"
curl --user admin:$env:APP_SECURITY_PASSWORD http://localhost:8081/api/logs/summary
curl --user admin:$env:APP_SECURITY_PASSWORD "http://localhost:8081/api/logs/FILE_ID/errors?level=ERROR&limit=100&offset=0"
```

Delete the file and its metadata:

For a scripted `DELETE`, first obtain the `XSRF-TOKEN` cookie with an authenticated `GET`, then send its decoded value in the `X-XSRF-TOKEN` header.

Supported sort fields are `uploadedAt`, `name`, `size`, and `errors`. Error-line filters accept `q`, `level` (`ERROR`, `WARN`, `FATAL`, or `EXCEPTION`), `limit` (1–500), and `offset`.

## Configuration

Multipart upload limits are set to 500 MB with a 2 MB disk spill threshold. Override `APP_STORAGE_LOCAL_BASE_DIR` to move the storage root. Database connection can be switched using `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, and `SPRING_DATASOURCE_PASSWORD`; for PostgreSQL, supply a JDBC PostgreSQL URL and credentials. Schema management is set to `update` for a small self-hosted deployment; use managed migrations and least-privilege credentials in production.

Uploads stream in 64 KiB buffers to a same-directory temporary file, calculate SHA-256 while copying, then atomically move into date-partitioned storage when the filesystem supports it. The scanner reads lines as a stream and stores only the latest 50 error samples. The `/summary` quota is a 500 MB per-file reference, not an aggregate storage quota.

## Production notes

Authentication is enabled by default with HTTP Basic and a per-request CSRF token for browser mutations. Set `APP_SECURITY_USERNAME` and the required `APP_SECURITY_PASSWORD` through a secret manager or environment; do not commit credentials. Use HTTPS in production so credentials and log contents are encrypted in transit. Restrict filesystem permissions, monitor free disk space, and configure backup/retention policies. Spring/Tomcat first spools multipart request data to temporary disk; configure adequate temp space for concurrent uploads. For object storage, implement `LogStorageService` with an S3-compatible, Google Cloud Storage, or Azure Blob adapter and bind it as the active bean. Keep metadata in PostgreSQL and use migrations when deploying multiple instances. Shared object storage is required when horizontally scaling beyond a single local-storage node.
