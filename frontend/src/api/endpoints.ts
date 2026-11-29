import { request } from "./client";
import type {
  AssistantRequest,
  AssistantResponse,
  ConfirmResult,
  CreateProductInput,
  Customer,
  CustomerDetail,
  Dashboard,
  PaymentProposal,
  ProposedAction,
  Product,
  Sale,
  SaleProposal,
  Task,
  TaskProposal,
} from "./types";

// PATCH body: API.md says `totalAmount: null` means "recalculate from catalog prices",
// but the copied SaleProposal type has `totalAmount: Money`. This keeps types.ts untouched.
export type SaleProposalPatch = Omit<SaleProposal, "totalAmount"> & { totalAmount: number | null };
export type AnyProposal = SaleProposal | SaleProposalPatch | PaymentProposal | TaskProposal;

// ---- reads ----
export const getDashboard = () => request<Dashboard>("GET", "/dashboard");
export const getCustomers = () => request<Customer[]>("GET", "/customers");
export const getCustomer = (id: string) => request<CustomerDetail>("GET", `/customers/${encodeURIComponent(id)}`);
export const getProducts = () => request<Product[]>("GET", "/products");
export const createProduct = (body: CreateProductInput) => request<Product>("POST", "/products", { body });
export const getSales = () => request<Sale[]>("GET", "/sales");
export const getTasks = (status: "PENDING" | "DONE" = "PENDING") =>
  request<Task[]>("GET", `/tasks?status=${status}`);
export const getDueTasks = () => request<Task[]>("GET", "/tasks/due");
export const completeTask = (id: string) => request<Task>("POST", `/tasks/${encodeURIComponent(id)}/complete`);

// ---- voice ----
export function transcribeAudio(blob: Blob, filename: string) {
  const form = new FormData();
  form.append("audio", blob, filename);
  return request<{ transcript: string }>("POST", "/voice/transcriptions", { form });
}

// ---- assistant ----
export const postCommand = (body: AssistantRequest) =>
  request<AssistantResponse>("POST", "/assistant/commands", { body });
export const patchAction = (actionId: string, proposal: AnyProposal) =>
  request<ProposedAction>("PATCH", `/assistant/actions/${encodeURIComponent(actionId)}`, { body: { proposal } });
export const confirmAction = (actionId: string) =>
  request<ConfirmResult>("POST", `/assistant/actions/${encodeURIComponent(actionId)}/confirm`);
export const cancelAction = (actionId: string) =>
  request<{ actionId: string; status: "CANCELLED" }>("POST", `/assistant/actions/${encodeURIComponent(actionId)}/cancel`);

// ---- demo (dev only) ----
export const advanceDay = () => request<{ now: string }>("POST", "/demo/advance-day");
export const resetDemo = () => request<{ now: string }>("POST", "/demo/reset");
