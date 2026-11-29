# VAANI frontend

Mobile-first React PWA for VAANI, the voice-first assistant for kirana shops.
Built from `API.md`, `FRONTEND_TASKS.md` and `overview.md`. Milestones M1 to M7 are all in this project.

**Stack:** Vite, React 18, TypeScript, Tailwind 3, React Router, TanStack Query, vite-plugin-pwa, lucide-react.

## Run it

```bash
npm install
cp .env.example .env.local     # optional, mocks are ON by default
npm run dev                    # http://localhost:5173
```

Open it in Chrome DevTools mobile view at 390px wide. The whole demo works with no backend.

Account creation and real shop-specific data require the backend. With the Docker Compose stack running, copy `frontend/.env.example` to `frontend/.env.local`, set `VITE_API_BASE_URL=http://localhost:8080/api/v1` and `VITE_USE_MOCKS=false`, then run Vite. Mock mode is a shared sample dataset and does not test account isolation.

New account registration creates an empty shop. Add the shop's products in **Stock** before recording sales; customer balances and sales are never copied from the demo shop.

- `npm run typecheck` checks the types.
- `npm run build` makes a production build in `dist/`.
- `npm run preview` serves the build on your LAN. The mic needs HTTPS, so on a phone use the Vercel URL or an HTTPS tunnel.

## Switch to the real backend (one env change)

In `.env.local`:

```
VITE_API_BASE_URL=https://<your-render-app>.onrender.com/api/v1
VITE_USE_MOCKS=false
```

Restart `npm run dev`. On Vercel, set the same two variables in Project Settings, then redeploy.
No code changes are needed. Every request goes through `src/api/client.ts`.

## Demo script (works on mocks and the real backend)

1. **Home:** seeded dashboard (low stock: Toor dal and Tea, top debtors: Sunita, Amit, Vikram).
2. **Ask tab, voice or type:**
   `Rahul ko paanch rice bag becha 2500 mein, 1500 cash diya, baaki kal dega. Kal subah supplier ko call yaad dilana.`
   The first quick chip fills this phrase in for you.
3. A **proposal card** appears: customer, items, total, paid, balance highlighted, two reminders. Tap **Edit** to change a field, then **Confirm**.
4. Check **Customers > Rahul** (₹1,000, ledger shows the ₹1,500 payment), **Stock** (rice down by 5), **Tasks** (two tasks).
5. Open the demo panel (add `?demo=1` to the URL, or long-press the VAANI logo for 1 second) and tap **Advance day**.
6. VAANI asks **"Did Rahul pay ₹1,000?"**. Reply `haan, UPI se de diya` (quick chip), then **Confirm**. Rahul goes to ₹0.
7. **Reset demo data** in the same panel restores the seed.

Other phrases the mock understands: `Rahul ka kitna baaki hai?`, `kitna rice bacha hai?`, `5 cheeni` then `haan` (clarification), `Sunita ne 500 UPI diye` (payment), `kal shaam supplier ko call yaad dilana` (task), `Geeta ko 2 chawal becha 900 mein` (new customer + price mismatch), `Sunita ko 10 tea becha` (only 6 in stock).

To test the error banner, run `window.__vaaniFail = true` in the browser console (simulates `LLM_UNAVAILABLE`). Set it back to `false` afterwards.

## Voice and Wispr Flow

Voice sits behind one adapter, `src/hooks/useVoiceInput.ts`, selected by `VITE_STT_MODE`:

- `server` (default): MediaRecorder (`audio/webm;codecs=opus`, or `audio/mp4` on iOS), then `POST /voice/transcriptions` with a single `audio` field. The transcript lands in the text box as an editable preview.
- `browser`: client-side dictation (Web Speech API), no upload. Use this, or swap the adapter for Wispr Flow, if the hackathon rules require it.

Typing always works. Mic denied, no mic, silence and `LLM_UNAVAILABLE` each show a short message and focus the text box.

The Ask screen shows VAANI's status (ready, listening, processing, speaking) with animated bars. Voice transcripts stay editable before sending. Every assistant reply is read aloud once the person has tapped the page (browsers block audio before that); use the speaker button to mute. Confirmed proposals are read aloud after the backend confirms the save.

## Structure

```
src/
  api/        types.ts (copied from API.md section 3), client.ts (the only fetch), endpoints.ts
  mocks/      in-browser mock backend: db.ts (seed + state), assistant.ts (Hinglish parser, PATCH, confirm), handlers.ts
  state/      chat.tsx  chat store: conversationId, proposal cards, confirm/cancel/edit, due-task polling
  hooks/      queries.ts, useVoiceInput.ts
  screens/    Home, Assistant, Customers, CustomerDetail, Stock, Tasks
  components/ AppShell, BottomNav, ProposalCard, EditProposalSheet, MicButton, ChatBubble, ErrorBanner, DemoPanel, ...
  lib/        formatINR.ts (the only money formatter), formatDate.ts
```

## Rules from the docs, and where they live

- **Never calculate business numbers:** the UI only displays values from the backend. The edit sheet sends computed fields back as received and uses `totalAmount: null` when quantities change and the total is untouched (`EditProposalSheet.tsx`).
- **Nothing is written until Confirm returns:** the card says "Proposal · not saved yet" and turns into "Recorded" only after `confirm` succeeds (`ProposalCard.tsx`, `chat.tsx`).
- **No double taps:** buttons are disabled while a request is in flight, and the store ignores a second confirm.
- **Backend clock only:** due tasks come from `GET /tasks/due`, polled every 15 s, on focus and after every confirm. Each task is announced once (`chat.tsx`).
- **Follow-ups:** the chat sends `taskId` for the active task and clears it when a proposal comes back. The Tasks screen shows "Ask in chat" for `PAYMENT_FOLLOWUP`, never "Mark done".
- **PWA:** app shell only. There is no runtime caching, so `/api` is never cached (`vite.config.ts`).

## Notes

- The mock layer is a small `fetch` interceptor (`src/mocks/browser.ts`) instead of MSW. It returns the same shapes, error codes and HTTP status codes, and needs no service-worker file. It also avoids a clash with the PWA service worker.
- `types.ts` is copied from `API.md`. The only addition is `SaleProposalPatch` in `endpoints.ts`, because the contract allows `totalAmount: null` in a PATCH body but the copied type does not.
- Fonts (Fraunces, DM Sans) load from Google Fonts. Without a connection the app falls back to system fonts.
- Replace the placeholder icons in `public/icons/` and `public/favicon.svg` with your own designs. The sizes are 192, 512, a maskable 512 and a 180 Apple touch icon.


## Deploy (Vercel + Render)

See `../DEPLOY.md` for the step-by-step. Short version: set `VITE_API_BASE_URL=https://<render-service>.onrender.com/api/v1` in Vercel, and `CORS_ALLOWED_ORIGINS=https://<your-app>.vercel.app` on Render.
Production builds never use mocks unless `VITE_USE_MOCKS=true`.
