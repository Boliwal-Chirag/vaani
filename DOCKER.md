# Run VAANI with Docker Compose

This starts the React frontend, Spring Boot API, and PostgreSQL database together.
The frontend is available at `http://localhost:8080`; API calls are proxied to the backend
inside the Compose network. PostgreSQL data is kept in the `postgres_data` volume.

## Requirements

- Docker Desktop installed and running (includes Docker Compose)
- A Gemini API key for live assistant parsing and server-side speech transcription

## Start

A `.env` file is optional for local use. To customize settings, from the repository root in PowerShell:

```powershell
Copy-Item .env.example .env
notepad .env
```

Add your `GEMINI_API_KEY` to `.env` if you have one. Set `JWT_SECRET` to a private random value at least 32 characters long. You can generate one in PowerShell with:

```powershell
(1..4 | ForEach-Object { [guid]::NewGuid().ToString('N') }) -join ''
```

Paste the output after `JWT_SECRET=` in `.env`, then save the file. If you skip this, the app starts with a built-in development-only secret; never use that default for a public deployment.

```powershell
docker compose up --build
```

Open `http://localhost:8080`. The first run builds both applications, applies the database
migrations, and seeds the local database. The backend waits for PostgreSQL to become healthy.

To stop the containers while keeping database data:

```powershell
docker compose down
```

To also delete the local database volume and its data:

```powershell
docker compose down --volumes
```

The default credentials in `.env.example` are for local development only. Never use
them for a public deployment. Keep `.env` private; it is ignored by Git.

## Use mocks instead

The Compose stack runs the real backend. To work with the frontend's built-in mock data instead,
run the frontend by itself with Vite and set `VITE_USE_MOCKS=true` in `frontend/.env.local`.
