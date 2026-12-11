# CIT AI&DS College ERP — Java edition

Spring Boot 3 (Java 17) backend + the original React UI. Data stays in the same SQLite file/schema as the old Electron app.

## Run
```
mvn package                      # builds the React UI (downloads Node automatically) and the jar
java -jar target/college-erp.jar
```
Open http://localhost:8080. Add `-PskipFrontend` to `mvn package` to skip the UI build.
Dev: `mvn spring-boot:run` in one terminal, `cd frontend && npm start` in another.

## Existing data
Copy your old `college-erp.sqlite` (plus `-wal` / `-shm` if present) into `data/`. A copy of your current data is already there. PINs keep working.

## Configuration
Edit `config/application.properties` (see `config/application.example.properties`) or use env vars:
`GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `ERP_SECRET_KEY` (encrypts the Google token and portal key; otherwise `data/secret.key` is generated), `server.address`, `server.port`.

## Layout
- `src/main/java/com/cit/erp/core` – framework-free logic (JDBC, services, Google, portal sync)
- `src/main/java/com/cit/erp/web`, `config` – thin Spring REST layer, session auth, security headers
- `frontend/` – React app; `src/erpApi.js` maps `window.erpAPI` to the REST API

## Notes / differences from the Electron app
- The server listens on 127.0.0.1 only. If you expose it on a LAN, put HTTPS in front of it.
- WhatsApp / Google tabs open in a new browser tab (no embedded webview). Excel export is a browser download; image pick is a file upload (max 1.5 MB).
- Reconnect Google and re-enter the portal sync key once (old Electron-encrypted secrets can't be read).
- `pin_hash` is no longer sent to the UI. Timetable edits now also trigger a portal sync.
- Rotate the Google client secret: it was hard-coded in the original zip.
- `data/` and `config/application.properties` contain private data and are git-ignored.
