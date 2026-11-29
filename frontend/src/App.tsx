import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { BrowserRouter, Route, Routes } from "react-router-dom";
import { AuthProvider } from "./AuthContext";
import { ApiRequestError } from "./api/client";
import { AppShell } from "./components/AppShell";
import { GuestOnly, RequireAuth } from "./components/RequireAuth";
import Assistant from "./screens/Assistant";
import CustomerDetail from "./screens/CustomerDetail";
import Customers from "./screens/Customers";
import Home from "./screens/Home";
import Login from "./screens/Login";
import Register from "./screens/Register";
import Stock from "./screens/Stock";
import Tasks from "./screens/Tasks";
import { ChatProvider } from "./state/chat";

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 5_000,
      refetchOnWindowFocus: true, // also re-checks due tasks when the app regains focus
      retry: (count, err) => err instanceof ApiRequestError && err.code === "NETWORK_ERROR" && count < 1,
    },
  },
});

export default function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <BrowserRouter>
        <AuthProvider>
          <Routes>
            <Route path="/login" element={<GuestOnly><Login /></GuestOnly>} />
            <Route path="/register" element={<GuestOnly><Register /></GuestOnly>} />
            <Route element={<RequireAuth />}>
              <Route element={<ChatProvider><AppShell /></ChatProvider>}>
              <Route index element={<Home />} />
              <Route path="assistant" element={<Assistant />} />
              <Route path="customers" element={<Customers />} />
              <Route path="customers/:id" element={<CustomerDetail />} />
              <Route path="stock" element={<Stock />} />
              <Route path="tasks" element={<Tasks />} />
              <Route path="*" element={<Home />} />
              </Route>
            </Route>
          </Routes>
        </AuthProvider>
      </BrowserRouter>
    </QueryClientProvider>
  );
}
