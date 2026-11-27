import { afterEach, expect, it, vi } from "vitest";
import { api, apiUrl } from "./api";
import { allGameChoices, emptyContent, gameInstant, gameMedia, gameSample, gameTimeInput } from "./games";

afterEach(() => vi.restoreAllMocks());

it("creates a choice game with two independent options and a valid correct option", () => {
  const { questions, pairs } = emptyContent("CHOICE");
  const [question] = questions;
  expect(pairs).toEqual([]);
  expect(questions).toHaveLength(1);
  const ids = question.options.map((option) => option.id);
  expect(new Set(ids).size).toBe(2);
  expect(ids).toContain(question.correctOptionId);
});

it("uses matching faces in memory samples and distinct faces in matching samples", () => {
  const memory = gameSample("MEMORY");
  const matching = gameSample("MATCH");
  expect(memory.pairs.length).toBeGreaterThan(0);
  expect(matching.pairs.length).toBeGreaterThan(0);
  expect(memory.pairs.every(({ left, right }) => left.label === right.label)).toBe(true);
  expect(matching.pairs.every(({ left, right }) => left.label !== right.label)).toBe(true);
});

it("round-trips scheduling times across midnight in Vietnam and preserves an empty due date", () => {
  const instant = "2026-11-26T17:15:00.000Z";
  expect(gameTimeInput(instant)).toBe("2026-11-27T00:15");
  expect(gameInstant("2026-11-27T00:15")).toBe(instant);
  expect(gameInstant("")).toBeNull();
});

it("uses the assignment-scoped media path for a child and the teacher path otherwise", () => {
  expect(gameMedia("child-1", "assignment-1", "file-1"))
    .toBe(apiUrl("/family/children/child-1/game-assignments/assignment-1/files/file-1/content"));
  expect(gameMedia(undefined, undefined, "file-1")).toBe(apiUrl("/files/file-1/content"));
});

it("paginates game choices without replacing the existing query filter", async () => {
  const signal = new AbortController().signal;
  const list = vi.spyOn(api, "list")
    .mockResolvedValueOnce({ data: ["game-1"], meta: { page: 0, size: 100, totalPages: 2, totalElements: 2 } })
    .mockResolvedValueOnce({ data: ["game-2"], meta: { page: 1, size: 100, totalPages: 2, totalElements: 2 } });

  expect(await allGameChoices<string>("/games?status=PUBLISHED", signal)).toEqual(["game-1", "game-2"]);
  expect(list.mock.calls).toEqual([
    ["/games?status=PUBLISHED&page=0&size=100", signal],
    ["/games?status=PUBLISHED&page=1&size=100", signal],
  ]);
});
