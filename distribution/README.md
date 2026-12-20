# CabSync — Docker Installation Guide

CabSync is a microservices-based cab booking and ride-sharing platform supporting passenger and driver management, shared rides, dynamic route modification, real-time GPS tracking, ETA updates and administrative monitoring.

This installation package allows you to run the complete CabSync platform locally using Docker without building the application from source.

## 1. Features

- Passenger and driver registration and authentication
- JWT-based authentication and role-based authorization
- Individual and shared ride booking
- Dynamic route modification
- Passenger consent-based route changes
- Real-time GPS tracking
- Dynamic ETA updates
- WebSocket-based live communication
- Administrative dashboard
- Persistent database storage
- Containerized microservices architecture

## 2. System Requirements

| Requirement | Recommendation |
|---|---|
| Operating system | Windows, macOS or Linux |
| Docker | Docker Desktop or Docker Engine |
| Docker Compose | Compose V2 |
| RAM | 8 GB or more recommended |
| Free disk space | 10 GB recommended |
| Internet connection | Required for image downloads and external routing |
| Architecture | Compatible with the published Docker images |

Apple Silicon and other ARM-based devices may require additional compatibility configuration.

You do not need to install Java, Maven, Node.js, MySQL, Redis or RabbitMQ separately.

## 3. Installation Package

```text
cabsync-install/
├── docker-compose.yml
├── .env.example
├── README.md
└── mysql/
    └── init.sql
```

The package contains the configuration required to download and run the complete application.

## 4. Installation

### Step 1: Install Docker

Download and install Docker Desktop from the official Docker website, or install Docker Engine with Docker Compose on Linux.

Verify your installation:

```bash
docker --version
docker compose version
```

Ensure Docker is running before continuing.

### Step 2: Extract the Installation Package

Extract the CabSync installation ZIP and open a terminal inside the extracted directory.

### Step 3: Configure Environment Variables

Create a `.env` file using the provided `.env.example` template.

For Linux, macOS or Git Bash:

```bash
cp .env.example .env
```

For Windows PowerShell:

```powershell
Copy-Item .env.example .env
```

Open `.env` and configure the following variables:

```dotenv
MYSQL_ROOT_PASSWORD=
RABBITMQ_USERNAME=admin
RABBITMQ_PASSWORD=
JWT_SECRET=
CABRIDE_ADMIN_EMAIL=
CABRIDE_ADMIN_PASSWORD=
```

| Variable | Description |
|---|---|
| MYSQL_ROOT_PASSWORD | Unique MySQL password |
| RABBITMQ_USERNAME | RabbitMQ username |
| RABBITMQ_PASSWORD | Unique RabbitMQ password |
| JWT_SECRET | Random JWT signing secret of at least 32 bytes |
| CABRIDE_ADMIN_EMAIL | Optional administrator email |
| CABRIDE_ADMIN_PASSWORD | Optional administrator password, minimum 12 characters |

Generate a secure random secret using OpenSSL, if available:

```bash
openssl rand -hex 32
```

Generate separate values for each required password and secret.

To enable administrator account initialization, provide both administrator credentials before the first startup.

Never share or commit your `.env` file.

### Step 4: Validate Configuration

```bash
docker compose config --quiet
```

Resolve any configuration errors before proceeding.

### Step 5: Download Docker Images

```bash
docker compose pull
```

All CabSync application images are publicly available on Docker Hub. A Docker Hub account is generally not required, subject to anonymous download limits.

The initial download may take several minutes depending on your internet connection.

### Step 6: Start CabSync

```bash
docker compose up -d --no-build
```

Docker Compose will create the application containers, internal network and persistent storage.

During the first startup, MySQL automatically initializes the following databases:

- auth_db
- user_db
- driver_db
- ride_db

Allow sufficient time for the backend services to initialize and register with the service registry.

### Step 7: Verify Installation

```bash
docker compose ps
```

The platform consists of 11 containers.

Check the Eureka dashboard to confirm that all six backend client services are registered.

## 5. Access the Application

| Component | Address |
|---|---|
| CabSync frontend | http://localhost:3000 |
| API Gateway | http://localhost:8080 |
| Service Registry | http://localhost:8761 |
| Gateway health | http://localhost:8080/actuator/health |
| Frontend health | http://localhost:3000/health |

Open the CabSync frontend in your browser to begin.

Passenger and driver accounts can be created through the application. Administrator access requires the configured administrator credentials.

Allow browser location permissions when using live GPS tracking.

## 6. Application Architecture

```text
                  Browser
                     |
              React + Nginx
                     |
                API Gateway
                     |
      +--------------+--------------+
      |              |              |
 Auth Service   User Service   Driver Service
      |              |              |
      +--------------+--------------+
                     |
                Ride Service

               Admin Service

      Eureka — Service Discovery
      MySQL — Persistent Storage
      Redis — Caching and Live State
      RabbitMQ — Asynchronous Messaging
      OSRM — External Routing Service
```

The architecture above is a simplified conceptual representation.

## 7. Docker Images

### CabSync Application Images

| Service | Docker Hub image |
|---|---|
| Service Registry | prashantsharmaknp8/cabsync-service-registry:latest |
| API Gateway | prashantsharmaknp8/cabsync-api-gateway:latest |
| Auth Service | prashantsharmaknp8/cabsync-auth-service:latest |
| User Service | prashantsharmaknp8/cabsync-user-service:latest |
| Driver Service | prashantsharmaknp8/cabsync-driver-service:latest |
| Ride Service | prashantsharmaknp8/cabsync-ride-service:latest |
| Admin Service | prashantsharmaknp8/cabsync-admin-service:latest |
| Frontend | prashantsharmaknp8/cabsync-frontend:latest |

### Infrastructure Images

| Component | Docker image |
|---|---|
| MySQL | mysql:8.4 |
| Redis | redis:7.4 |
| RabbitMQ | rabbitmq:4-management |

## 8. Managing CabSync

### Check container status

```bash
docker compose ps
```

### Stop the application

```bash
docker compose stop
```

### Start stopped containers

```bash
docker compose start
```

### Restart the application

```bash
docker compose restart
```

### View application logs

```bash
docker compose logs -f
```

### View logs for a specific service

```bash
docker compose logs -f ride-service
```

### Update the application

Back up important data before applying updates.

```bash
docker compose pull
docker compose up -d --no-build
```

The application uses the mutable `latest` image tag. Future updates may introduce compatibility changes.

### Remove containers while preserving persistent data

```bash
docker compose down
```

This removes the application containers and network while preserving named volumes.

## 9. Persistent Storage

CabSync uses the following named Docker volumes:

| Volume | Purpose |
|---|---|
| cabsync-distribution_mysql_data | Persistent application database |
| cabsync-distribution_rabbitmq_data | Persistent messaging infrastructure |

Stopping or recreating containers does not normally delete these volumes.

Redis data is not configured for durable persistence in this distribution.

### Warning: Complete Data Reset

The following command permanently removes the distribution stack's named volumes and stored application data:

```bash
docker compose down -v
```

Only execute this command if you intentionally want to reset the entire installation.

## 10. Troubleshooting

### Docker daemon is not running

Start Docker Desktop or Docker Engine and retry the command.

### Port already in use

Ensure that ports 3000, 8080 and 8761 are available.

Stop conflicting applications or Docker containers before starting CabSync.

### Backend services are unavailable

Check the container status:

```bash
docker compose ps -a
```

Inspect the relevant logs:

```bash
docker compose logs --tail=100 auth-service
docker compose logs --tail=100 api-gateway
docker compose logs --tail=100 ride-service
```

Verify service registration through the Eureka dashboard.

### Database connection failure

Check the MySQL container:

```bash
docker compose logs --tail=100 mysql
```

Verify that the database credentials in `.env` are correct.

MySQL initialization scripts execute only when initializing an empty database volume. Changing the root password in `.env` after initialization does not automatically change the existing database password.

### Frontend loads but API requests fail

Verify that the API Gateway and required backend services are running.

If the gateway was recreated, restarting the frontend may resolve stale upstream DNS resolution:

```bash
docker compose restart frontend
```

### Live GPS tracking does not work

- Allow location access in your browser.
- Access the application through localhost.
- Verify the WebSocket connection.
- Ensure the ride service is running.

### Route calculation fails

Verify your internet connection. CabSync depends on an external OSRM routing service, whose availability and usage limits are outside the application's control.

### Image architecture is unsupported

Verify whether the published Docker images support your device architecture. Emulation may be required on ARM-based devices.

## 11. Security

This distribution is intended for local development, demonstrations and evaluation.

- Generate unique credentials for every installation.
- Never expose the `.env` file.
- Do not use default development secrets.
- Application ports are restricted to localhost.
- Infrastructure services communicate through the internal Docker network.
- Administrator credentials must be kept private.

Additional security hardening, dedicated database users, HTTPS, backups and monitoring are required before production deployment.

## 12. Technology Stack

| Layer | Technology |
|---|---|
| Backend | Java 17, Spring Boot |
| Microservices | Spring Cloud |
| API Gateway | Spring Cloud Gateway |
| Service Discovery | Netflix Eureka |
| Authentication | JWT, Spring Security |
| Frontend | React, Vite |
| Styling | Tailwind CSS |
| Maps | Leaflet |
| Real-time Communication | WebSocket, STOMP |
| Database | MySQL |
| Cache | Redis |
| Messaging | RabbitMQ |
| Routing | OSRM |
| Web Server | Nginx |
| Containerization | Docker |
| Orchestration | Docker Compose |
| Image Distribution | Docker Hub |

## 13. Project Status

CabSync is a containerized cab management and ride-sharing platform developed for learning, demonstration and evaluation.

The existing development environment has undergone integration testing. Fresh-machine installation verification and cross-platform image compatibility testing are pending.

## 14. Author

**Prashant Sharma**

CabSync — Cab Management and Ride-Sharing Platform.