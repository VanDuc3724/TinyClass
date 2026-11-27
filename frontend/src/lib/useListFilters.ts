import { useLayoutEffect, useState } from "react";
import type { FormEvent } from "react";
import { useLocation, useSearchParams } from "react-router-dom";

export function useListFilters() {
  const [params, setParams] = useSearchParams();
  const location = useLocation();
  const q = params.get("q") || "";
  const status = params.get("status") || "";
  const page = Math.max(0, Number(params.get("page")) || 0);
  const [search, setSearch] = useState(q);
  const [previous, setPrevious] = useState({ key: location.key, query: q });

  if (location.key !== previous.key) {
    setPrevious({ key: location.key, query: q });
    // A search navigation may commit after the user has typed the next draft.
    if (q !== previous.query && !location.state?.searchSubmitted) {
      setSearch(q);
    }
  }

  useLayoutEffect(() => {
    const restore = () => setSearch(new URLSearchParams(window.location.search).get("q") || "");
    window.addEventListener("popstate", restore);
    return () => window.removeEventListener("popstate", restore);
  }, []);

  function submitSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const value = String(new FormData(event.currentTarget).get("q") ?? "");
    setParams({ q: value, status, page: "0" }, { state: { searchSubmitted: true } });
  }

  function filter(values: { status?: string; page?: string }) {
    setParams({ q, status, ...values });
  }

  function reset() {
    setSearch("");
    setParams({});
  }

  return { q, status, page, search, setSearch, submitSearch, filter, reset };
}
