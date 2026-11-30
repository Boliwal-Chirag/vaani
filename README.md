# VAANI

**Your business, one conversation away.**

VAANI is a mobile-first web app for neighbourhood shop owners. It helps capture everyday shop activity by voice or text, review the details, and confirm before a record is saved.

- **Live app:** [VAANI](https://vaani-1-ctvy.onrender.com)
- **Backend health:** [API health endpoint](https://vaani-4c1n.onrender.com/api/v1/health)

## Features

- Shop accounts with shop-scoped records.
- Sale and customer-payment proposals that can be edited, confirmed, or cancelled.
- Tasks and reminders.
- Customer balance and stock questions.
- Voice capture with an editable transcript, plus text input.
- Responsive Home, Customers, Stock, Tasks, and Ask screens.

An action is saved only after the owner confirms it and the backend reports success. Voice-based vendor purchases, arbitrary voice-note storage, GST filing, payment processing, and automated WhatsApp/SMS are not currently supported.

## Run the frontend without secrets

The frontend uses a mock backend by default in development. It needs no API keys or running server:

````powershell
cd frontend
npm install
npm run dev
````

Open [http://localhost:5173](http://localhost:5173). Mock mode uses sample data; it is for exploring the UI and does not test real backend behavior or account isolation.

## Run the full app with Docker

You need Docker Desktop with Docker Compose. From the repository root in PowerShell:

````powershell
Copy-Item .env.docker.example .env
notepad .env
````

Set `JWT_SECRET` to a private random value of at least 32 characters. Generate one in PowerShell:

````powershell
(1..4 | ForEach-Object { [guid]::NewGuid().ToString('N') }) -join ''
````

For real assistant interpretation and server-side voice transcription, set `GEMINI_API_KEY` in `.env`. The backend can start without it, but model-dependent operations will not work. Then run:

````powershell
docker compose up --build
````

Open [http://localhost:8080](http://localhost:8080). The first build can take several minutes while Docker downloads images and Maven dependencies.

Stop the containers while keeping database data:

````powershell
docker compose down
````

To also delete the local database and its data, run `docker compose down --volumes`. This is destructive. See [DOCKER.md](DOCKER.md) for details.

## Connect Vite to a real backend

Create `frontend/.env.local`:

````dotenv
VITE_API_BASE_URL=http://localhost:8080/api/v1
VITE_USE_MOCKS=false
VITE_STT_MODE=server
````

For a deployed backend, set `VITE_API_BASE_URL` to its full URL ending in `/api/v1`. Restart Vite after changing environment variables. New shops start empty; add products in **Stock** before trying sales.

## Voice requirements

- Server transcription uses the browser microphone, uploads audio to the backend, and requires a Gemini API key.
- Microphone access requires HTTPS in deployment; `localhost` is supported for development.
- Transcripts appear as editable text before being sent.
- Spoken replies use the browser's built-in speech synthesis; availability varies by device and browser.
- Text input remains available if microphone access or transcription is unavailable.

## Technology

| Area | Technology |
| --- | --- |
| Frontend | React 18, TypeScript, Vite, Tailwind CSS, React Router, TanStack Query |
| PWA | vite-plugin-pwa |
| Backend | Java 21, Spring Boot 3 |
| Database | PostgreSQL, Flyway |
| Assistant / transcription | Google Gemini API |
| Local orchestration / hosting | Docker Compose / Render |

## Useful commands

Run these from `frontend/`:

````powershell
npm run typecheck
npm test
npm run build
npm run preview
````

## Repository layout

````text
backend/       Spring Boot API, migrations, and backend tests
frontend/      React PWA, screens, voice hooks, and mock backend
docs/files/    API contract and project documentation
docker-compose.yml
DOCKER.md
````

## Security

Never commit `.env`, API keys, database passwords, JWT secrets, or real shop data. `.env` is ignored by Git. Mock data is sample data, not proof of production tenant isolation. Use strong, separate secrets and suitable database backups for any public deployment.

VAANI is an early-stage project. Accuracy across accents and noisy shops, sustained usage, willingness to pay, and business impact still need validation with shop owners.

