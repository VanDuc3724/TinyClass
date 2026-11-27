import { afterEach, expect, it, vi } from "vitest";
import { api } from "./api";
import { addDays, businessLocal, localInstant, scheduleClasses, sessionHours, weekStart } from "./schedule";

afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

it("normalizes a Sunday to Monday and handles a leap day", () => {
  expect(weekStart("2026-11-29")).toBe("2026-11-23");
  expect(addDays("2028-02-28", 1)).toBe("2028-02-29");
});

it("falls back to the current Vietnam week when an input date is invalid", () => {
  vi.useFakeTimers({ toFake: ["Date"] });
  vi.setSystemTime(new Date("2026-11-22T17:01:00Z"));

  expect(weekStart("2026-02-30")).toBe("2026-11-23");
  expect(weekStart("2026-2-1")).toBe("2026-11-23");
});

it("formats the ending date for a session that crosses local midnight", () => {
  const startsAt = "2026-11-26T16:30:00.000Z";
  const endsAt = "2026-11-26T17:15:00.000Z";

  expect(businessLocal(endsAt)).toBe("2026-11-27T00:15");
  expect(localInstant("2026-11-27T00:15")).toBe(endsAt);
  expect(sessionHours({ startsAt, endsAt })).toBe("23:30 – 27/11 · 00:15");
});

it("collects schedule classes across pages with the caller's abort signal", async () => {
  const first = { id: "class-1", name: "Lớp Mầm", status: "ACTIVE" };
  const second = { id: "class-2", name: "Lớp Chồi", status: "ACTIVE" };
  const signal = new AbortController().signal;
  const list = vi.spyOn(api, "list")
    .mockResolvedValueOnce({ data: [first], meta: { page: 0, size: 100, totalPages: 2, totalElements: 2 } })
    .mockResolvedValueOnce({ data: [second], meta: { page: 1, size: 100, totalPages: 2, totalElements: 2 } });

  expect(await scheduleClasses("/classes", signal)).toEqual([first, second]);
  expect(list.mock.calls).toEqual([
    ["/classes?page=0&size=100", signal],
    ["/classes?page=1&size=100", signal],
  ]);
});
