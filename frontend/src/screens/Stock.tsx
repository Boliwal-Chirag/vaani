import { Search, TriangleAlert } from "lucide-react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { MoneyText } from "../components/MoneyText";
import { Page } from "../components/Page";
import { EmptyState, ErrorState, ListSkeleton } from "../components/states";
import { useProducts } from "../hooks/queries";
import { formatNumber } from "../lib/formatINR";
import { createProduct } from "../api/endpoints";

const emptyItem = { name: "", unit: "kg", price: "", currentStock: "", lowStockThreshold: "", aliases: "" };

export default function Stock() {
  const q = useProducts();
  const qc = useQueryClient();
  const [term, setTerm] = useState("");
  const [adding, setAdding] = useState(false);
  const [form, setForm] = useState(emptyItem);
  const [saveError, setSaveError] = useState("");
  const addProduct = useMutation({
    mutationFn: createProduct,
    onSuccess: async () => {
      await Promise.all([qc.invalidateQueries({ queryKey: ["products"] }), qc.invalidateQueries({ queryKey: ["dashboard"] })]);
      setForm(emptyItem); setAdding(false); setSaveError("");
    },
    onError: (error) => setSaveError(error instanceof Error ? error.message : "Couldn't add this product."),
  });
  const list = (q.data ?? []).filter((p) => p.name.toLowerCase().includes(term.trim().toLowerCase()));
  const lowCount = (q.data ?? []).filter((p) => p.isLowStock).length;
  const submitProduct = (event: FormEvent) => {
    event.preventDefault(); setSaveError("");
    addProduct.mutate({
      name: form.name.trim(), unit: form.unit.trim(), price: Number(form.price),
      currentStock: Number(form.currentStock), lowStockThreshold: Number(form.lowStockThreshold), aliases: form.aliases.trim(),
    });
  };

  return (
    <Page title="Stock" subtitle={q.data ? (lowCount ? `${lowCount} item${lowCount > 1 ? "s" : ""} running low` : "Everything is well stocked") : undefined}
      action={<button type="button" className="btn-primary min-h-[44px] px-3.5 text-[15px]" onClick={() => { setAdding((value) => !value); setSaveError(""); }}>{adding ? "Close" : "Add item"}</button>}>
      {adding && (
        <form className="slip mb-5 space-y-4 p-4" onSubmit={submitProduct}>
          <div><h2 className="font-display text-[21px] font-bold">Add a product</h2><p className="text-[14px] text-ink-soft">Enter this shop’s own price and stock.</p></div>
          {saveError && <p role="alert" className="rounded-xl bg-brick-light px-3 py-2 text-[14px] font-semibold text-brick">{saveError}</p>}
          <label className="block"><span className="label">Product name</span><input className="field" required maxLength={120} value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} placeholder="e.g. Rice bag (25kg)" /></label>
          <div className="grid grid-cols-2 gap-3">
            <label className="block"><span className="label">Unit</span><input className="field" required maxLength={40} value={form.unit} onChange={(e) => setForm({ ...form, unit: e.target.value })} placeholder="kg, bag, pack" /></label>
            <label className="block"><span className="label">Price (₹)</span><input className="field" type="number" min="0" step="1" required value={form.price} onChange={(e) => setForm({ ...form, price: e.target.value })} /></label>
            <label className="block"><span className="label">Stock quantity</span><input className="field" type="number" min="0" step="1" required value={form.currentStock} onChange={(e) => setForm({ ...form, currentStock: e.target.value })} /></label>
            <label className="block"><span className="label">Low stock alert below</span><input className="field" type="number" min="0" step="1" required value={form.lowStockThreshold} onChange={(e) => setForm({ ...form, lowStockThreshold: e.target.value })} /></label>
          </div>
          <label className="block"><span className="label">Other names (optional)</span><input className="field" maxLength={300} value={form.aliases} onChange={(e) => setForm({ ...form, aliases: e.target.value })} placeholder="Hindi or common names, comma-separated" /></label>
          <button className="btn-primary w-full" type="submit" disabled={addProduct.isPending}>{addProduct.isPending ? "Adding…" : "Save product"}</button>
        </form>
      )}
      <div className="relative mb-4">
        <Search className="pointer-events-none absolute left-3.5 top-1/2 h-5 w-5 -translate-y-1/2 text-ink-soft" aria-hidden />
        <input className="field pl-11" placeholder="Search products" value={term} onChange={(e) => setTerm(e.target.value)} aria-label="Search products" />
      </div>
      {q.isPending && <ListSkeleton rows={6} />}
      {q.isError && <ErrorState error={q.error} onRetry={() => q.refetch()} />}
      {q.data && list.length === 0 && (
        <EmptyState
          title={q.data.length === 0 ? "No products yet" : "No products found"}
          hint={q.data.length === 0 ? "Add your shop’s products to begin tracking stock and recording sales." : "Try a different name."}
        />
      )}
      {list.length > 0 && (
        <ul className="slip divide-y divide-cream-line overflow-hidden">
          {list.map((p) => (
            <li
              key={p.id}
              className={`flex min-h-[80px] items-center justify-between gap-4 px-4 py-3 ${p.isLowStock ? "bg-brick-light/50 shadow-[inset_5px_0_0_0_#B0301F]" : ""}`}
            >
              <div className="min-w-0">
                <p className="truncate text-[17px] font-medium">{p.name}</p>
                <p className="text-[15px] text-ink-soft"><MoneyText amount={p.price} /> per {p.unit}</p>
                <p className="text-[14px] text-ink-soft">Alert below {formatNumber(p.lowStockThreshold)}</p>
              </div>
              <div className="shrink-0 text-right">
                <p className={`num font-display text-[28px] font-bold leading-none ${p.isLowStock ? "text-brick" : "text-ink"}`}>
                  {formatNumber(p.currentStock)} <span className="font-sans text-[15px] font-medium text-ink-soft">{p.unit}</span>
                </p>
                {p.isLowStock ? (
                  <span className="mt-1.5 inline-flex items-center gap-1 rounded-full bg-brick px-2.5 py-0.5 text-[14px] font-bold text-white">
                    <TriangleAlert className="h-3.5 w-3.5" aria-hidden /> Low stock
                  </span>
                ) : (
                  <span className="mt-1 block text-[14px] text-ink-soft">in stock</span>
                )}
              </div>
            </li>
          ))}
        </ul>
      )}
    </Page>
  );
}
