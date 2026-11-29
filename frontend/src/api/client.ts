// The ONLY place that talks to the network. Everything else goes through endpoints.ts.
import { readSession } from "../authSession";

// Order: VITE_API_BASE_URL (Vercel env var or .env.production) > the deployed Render backend in production builds > "/api/v1" in dev (mocks).
const RENDER_BACKEND = "https://vaani-backend-j90i.onrender.com/api/v1";
const FALLBACK_BASE = import.meta.env.PROD ? RENDER_BACKEND : "/api/v1";
export const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL || FALLBACK_BASE).replace(/\/+$/, "");

export class ApiRequestError extends Error {
  code: string;
  status: number;
  constructor(code: string, message: string, status: number) {
    super(message);
    this.name = "ApiRequestError";
    this.code = code;
    this.status = status;
  }
}

export function toApiError(e: unknown): ApiRequestError {
  if (e instanceof ApiRequestError) return e;
  return new ApiRequestError("UNKNOWN", "Something went wrong. Please try again.", 0);
}

interface RequestOptions {
  body?: unknown;
  form?: FormData;
}

export async function request<T>(method: string, path: string, opts: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = { Accept: "application/json" };
  const accessToken = readSession()?.accessToken;
  if (accessToken) headers.Authorization = `Bearer ${accessToken}`;
  let body: BodyInit | undefined;
  if (opts.form) {
    // Do NOT set Content-Type: the browser adds the multipart boundary.
    body = opts.form;
  } else if (opts.body !== undefined) {
    headers["Content-Type"] = "application/json";
    body = JSON.stringify(opts.body);
  }

  let res: Response;
  try {
    res = await fetch(`${API_BASE_URL}${path}`, { method, headers, body });
  } catch {
    throw new ApiRequestError(
      "NETWORK_ERROR",
      "Can't reach the server. Check your internet connection and try again.",
      0,
    );
  }

  if (!res.ok) {
    if (res.status === 401) window.dispatchEvent(new Event("vaani:unauthorized"));
    let code = `HTTP_${res.status}`;
    let message = "Something went wrong. Please try again.";
    try {
      const data = await res.json();
      if (data?.error?.code) {
        code = data.error.code;
        message = data.error.message ?? message;
      }
    } catch {
      /* not JSON, keep defaults */
    }
    throw new ApiRequestError(code, message, res.status);
  }

  if (res.status === 204) return undefined as T;
  try {
    return (await res.json()) as T;
  } catch {
    // 200 but not JSON: almost always a wrong VITE_API_BASE_URL (the host served index.html instead of the API).
    throw new ApiRequestError(
      "BAD_RESPONSE",
      "The server sent an unexpected reply. Check that the app points at the VAANI backend.",
      res.status,
    );
  }
}
