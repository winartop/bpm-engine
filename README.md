# bpm-engine

**Enterprise Business Process & SLA Orchestration Engine**

**bpm-engine** adalah layanan _backend_ bergaya _enterprise_ yang menggabungkan **Workflow Orchestration (Camunda BPM / BPMN 2.0)** dengan arsitektur _event-driven_ yang tangguh untuk mengelola alur pengajuan bisnis, _automated/manual task allocation_, dan pemantauan _Service Level Agreement_ (SLA) secara _real-time_.

Proyek ini merepresentasikan pola arsitektur inti yang digunakan pada sistem _Loan Origination System_ (LOS) dan _Business Process Management_ berskala nasional.

## 🎯 Arsitektur & Pola Desain Utama (Engineering Highlights)

Untuk menjamin ketahanan sistem, keterlacakan proses, dan konsistensi data di lingkungan _high-concurrency_, `bpm-engine` mengimplementasikan standar arsitektur berikut:

1. **BPMN 2.0 Workflow Orchestration (Camunda BPM):** Memisahkan definisi alur bisnis (`.bpmn`) dari kode imperatif—mendukung _Service Task_ (eksekusi otomatis), _User Task_ (penugasan manual untuk skor _borderline_), serta _Boundary Timer Event_ untuk eskalasi SLA.
2. **Transactional Outbox Pattern:** Mengatasi _dual-write problem_ dengan menyimpan data bisnis (`applications`), jejak audit (`application_audit_logs`), dan _event_ pesan (`outbox_events`) dalam satu transaksi database lokal (ACID) sebelum dipublikasikan secara asinkron ke RabbitMQ. Hanya _Outbox Relay_ yang mem-_publish_ ke broker, termasuk untuk pesan retry dan DLQ.
3. **RabbitMQ 3-Queue Pattern (`Work` $\rightarrow$ `Retry` $\rightarrow$ `DLQ`):**
   - `bpm.work.queue`: Antrean utama untuk eksekusi tugas asinkron (_external scoring_).
   - `bpm.retry.queue`: Antrean penunda berbasis TTL (_Time-To-Live_) tanpa _consumer_ aktif untuk meredam kegagalan sementara (_transient failure_) layanan eksternal.
   - `bpm.dlq.queue`: _Dead Letter Queue_ untuk mengisolasi kegagalan permanen ($\ge 3$ percobaan) tanpa memblokir antrean utama (_head-of-line blocking_).
4. **End-to-End Idempotency:** Mencegah duplikasi transaksi melalui validasi header `X-Idempotency-Key` pada semua endpoint `POST` di sisi API (replay respons atau `422` bila payload berbeda) serta pengecekan status/token proses di sisi _worker_ (_consumer idempotency_).
5. **Concurrency Control (`Optimistic Locking`):** Menggunakan kolom `version` (`@Version`) untuk mencegah _race condition_ antara _Workflow Worker_ dan _SLA Watchdog_ saat memperbarui entitas yang sama.
6. **Edge Protection (`Rate Limiting`):** Menerapkan algoritma _Token Bucket_ (Bucket4j) untuk melindungi endpoint publik dari lonjakan trafik ekstrem (_traffic spike_).
7. **Observability & Auditability:** Pelacakan lintas proses menggunakan `X-Correlation-ID` (SLF4J MDC) serta pencatatan riwayat setiap transisi proses secara lengkap.

## 🔄 Alur Kerja Sistem (System Flow)

```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant API as BPM Engine API<br/>(Rate Limiter & Idempotency)
    participant BPM as Camunda BPM<br/>(BPMN 2.0 Engine)
    participant DB as PostgreSQL<br/>(ACID + Outbox)
    participant Relay as Outbox Relay<br/>(Scheduler)
    participant RMQ as RabbitMQ<br/>(Work / Retry / DLQ)
    participant Worker as Scoring Worker
    participant Ext as External Scoring<br/>(Simulated Service)

    Client->>API: POST /api/v1/applications (X-Idempotency-Key)
    API->>BPM: Start Process Instance (loan_approval_process)
    API->>DB: Save Application, Audit Log & Outbox Event (1 Tx)
    API-->>Client: 202 Accepted (applicationId, processInstanceId, slaDeadline)

    Relay->>DB: Poll PENDING outbox_events
    Relay->>RMQ: Publish to [bpm.work.exchange -> bpm.work.queue]
    Relay->>DB: Mark outbox event as PUBLISHED

    RMQ->>Worker: Consume message from [bpm.work.queue]
    Worker->>Ext: Request credit scoring

    alt Scoring Berhasil (Auto-Approve / Auto-Reject / Manual Review)
        Ext-->>Worker: 200 OK (Score)
        Worker->>BPM: Correlate Message / Complete External Task
        Worker->>DB: Update status & Audit Log
        Worker->>RMQ: ACK message
    else Transient Error (Retry < 3)
        Ext-->>Worker: 500 / Timeout
        Worker->>DB: retryCount+1, Audit Log & Outbox SCORING_RETRY (1 Tx)
        Worker->>RMQ: ACK message
        Relay->>RMQ: Publish to [bpm.retry.queue] (TTL 5s)
        Note over RMQ: TTL habis -> otomatis kembali ke [bpm.work.queue]
    else Permanent Failure (Retry >= 3)
        Ext-->>Worker: 500 / Timeout
        Worker->>DB: Status FAILED_DLQ, Audit Log & Outbox SCORING_FAILED (1 Tx)
        Worker->>RMQ: ACK message
        Relay->>RMQ: Publish to [bpm.dlq.queue]
    end
```

## 🛠️ Tech Stack

- **Language & Framework:** Java 21, Spring Boot 3.5 (Web, Data JPA, Validation, Actuator, Scheduling)
- **Workflow Engine:** Camunda Platform 7 (Spring Boot Starter, BPMN 2.0)
- **Database & Migration:** PostgreSQL 16, Flyway Migration
- **Message Broker:** RabbitMQ (Spring AMQP)
- **Resilience & Rate Limiting:** Bucket4j (Token Bucket)
- **Testing:** JUnit 5, Mockito, Camunda BPM Assert, Testcontainers (PostgreSQL & RabbitMQ)
- **Infrastructure & CI:** Docker, Docker Compose, GitHub Actions

## 📁 Struktur Repositori

```text
bpm-engine/
├── .github/workflows/          # CI pipeline (build, unit & integration tests)
├── docs/                       # Dokumentasi teknis (TRD & User Stories)
│   ├── TRD.md
│   ├── SYSTEM_DESIGN.md
│   └── USER_STORIES.md
├── src/
│   ├── main/
│   │   ├── java/com/bpmengine/
│   │   │   │  ── Pintu masuk ──
│   │   │   ├── controller/     # REST API
│   │   │   ├── connector/      # Publisher & listener RabbitMQ (relay publisher, scoring consumer)
│   │   │   ├── scheduler/      # Job terjadwal (Outbox Relay, SLA Watchdog)
│   │   │   │  ── Orkestrasi ──
│   │   │   ├── activity/       # JavaDelegate & listener yang dipanggil BPMN
│   │   │   │  ── Logic bisnis ──
│   │   │   ├── service/        # Inti logic bisnis
│   │   │   │  ── Data & integrasi ──
│   │   │   ├── entity/         # JPA entity (tabel DB)
│   │   │   ├── repository/     # Akses DB (Spring Data)
│   │   │   ├── adapter/        # HTTP client ke layanan eksternal (scoring)
│   │   │   │  ── Pendukung ──
│   │   │   ├── dto/            # Request & response records
│   │   │   ├── constant/       # Enum status, aktor, jenis event
│   │   │   ├── exception/      # Exception & RFC 7807 handler
│   │   │   ├── config/         # Konfigurasi & filter (correlation id, RabbitMQ, rate limit)
│   │   │   └── utils/          # Utilitas (UUIDv7)
│   │   └── resources/
│   │       ├── bpmn/           # Definisi proses bisnis (loan-approval.bpmn)
│   │       ├── db/migration/   # Skrip versi skema Flyway (V1–V4)
│   │       └── application.yml
│   └── test/                   # Mengikuti struktur main: unit, BPMN & Testcontainers tests
├── docker-compose.yml          # Infrastruktur lokal (PostgreSQL & RabbitMQ)
├── pom.xml
└── README.md
```

## 🚀 Cara Menjalankan Proyek (Local Setup)

### Prasyarat

- Java 21+
- Maven 3.9+
- Docker & Docker Compose

### 1. Clone Repositori & Jalankan Infrastruktur

Jalankan PostgreSQL dan RabbitMQ menggunakan Docker Compose:

```bash
git clone https://github.com/<username>/bpm-engine.git
cd bpm-engine
docker compose up -d
```

- **PostgreSQL:** `localhost:5432` (db: `bpm_engine_db`, user: `bpm_user`, pass: `bpm_pass`)
- **RabbitMQ AMQP:** `localhost:5673`
- **RabbitMQ Management UI:** `http://localhost:15673` (user: `guest`, pass: `guest`)

> Port RabbitMQ sengaja dibuat 5673/15673 agar tidak bentrok dengan instance RabbitMQ lain di mesin lokal. Semua port host bisa diubah lewat `POSTGRES_PORT`, `RABBITMQ_AMQP_PORT`, dan `RABBITMQ_UI_PORT`.

### 2. Jalankan Aplikasi Spring Boot

Flyway akan otomatis mengeksekusi migrasi skema tabel aplikasi (dan Camunda akan menginisialisasi tabel engine) saat aplikasi pertama kali berjalan:

```bash
./mvnw spring-boot:run
```

Port default `8080`. Jika sudah terpakai, jalankan dengan `SERVER_PORT=8085 ./mvnw spring-boot:run`.

### 3. Eksplorasi API & Camunda Webapp

- **Swagger UI (OpenAPI):** `http://localhost:8080/swagger-ui.html`
- **Camunda Cockpit / Tasklist:** `http://localhost:8080/camunda`

## 📡 Contoh Penggunaan API

### Membuat Pengajuan Baru (`POST /api/v1/applications`)

```bash
curl -X POST http://localhost:8080/api/v1/applications \
  -H "Content-Type: application/json" \
  -H "X-Idempotency-Key: 550e8400-e29b-41d4-a716-446655440000" \
  -d '{
    "applicantName": "Winarto",
    "nationalId": "3171234567890001",
    "loanAmount": 25000000,
    "tenorMonths": 24
  }'
```

**Respons (`202 Accepted`):**

```json
{
  "applicationId": "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d",
  "applicationNumber": "APP-20261214-0001",
  "processInstanceId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "status": "SUBMITTED",
  "slaDeadline": "2026-12-14T12:00:00Z"
}
```

## 🧪 Menjalankan Pengujian (Unit & Integration Tests)

Pastikan Docker daemon aktif karena _integration test_ menggunakan **Testcontainers** untuk menjalankan kontainer PostgreSQL dan RabbitMQ terisolasi:

```bash
./mvnw test
```

> **Pengguna Colima (macOS):** Testcontainers mencari socket di `/var/run/docker.sock`. Arahkan ke socket Colima terlebih dahulu:
>
> ```bash
> export DOCKER_HOST="unix://${HOME}/.colima/default/docker.sock"
> export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock
> ```

## 📄 Dokumentasi Lanjutan

- [System Design (diagram, transaksi, konkurensi, ADR)](docs/SYSTEM_DESIGN.md)
- [Technical Requirements Document (TRD)](docs/TRD.md)
- [User Stories & Acceptance Criteria](docs/USER_STORIES.md)
