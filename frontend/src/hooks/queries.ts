import { useQuery } from "@tanstack/react-query";
import {
  getCustomer, getCustomers, getDashboard, getDueTasks, getProducts, getSales, getTasks,
} from "../api/endpoints";

export const useDashboard = () => useQuery({ queryKey: ["dashboard"], queryFn: getDashboard });
export const useCustomers = () => useQuery({ queryKey: ["customers"], queryFn: getCustomers });
export const useCustomer = (id: string) => useQuery({ queryKey: ["customer", id], queryFn: () => getCustomer(id) });
export const useProducts = () => useQuery({ queryKey: ["products"], queryFn: getProducts });
export const useSales = () => useQuery({ queryKey: ["sales"], queryFn: getSales });
export const useTasks = (status: "PENDING" | "DONE") =>
  useQuery({ queryKey: ["tasks", status], queryFn: () => getTasks(status) });

/** Which tasks are due is decided by the backend clock (GET /tasks/due), never the browser clock. */
export const useDueTasks = () =>
  useQuery({
    queryKey: ["tasks", "due"],
    queryFn: getDueTasks,
    refetchInterval: 15_000,
    refetchOnWindowFocus: true,
  });
