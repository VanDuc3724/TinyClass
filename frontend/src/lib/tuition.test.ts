import { expect, it } from "vitest";
import { moneyVnd, tuitionChangeMinimum } from "./tuition";
import type { TeacherAgreement } from "./tuition";

const agreement: TeacherAgreement = {
  id: "agreement-1",
  classId: "class-1",
  className: "Lớp Mầm",
  enrollmentId: "enrollment-1",
  studentId: "student-1",
  studentName: "Bé Mây",
  effectiveFrom: "2026-11-01",
  effectiveTo: null,
  pricingMode: "MONTHLY_FIXED",
  collectionTiming: "AT_PERIOD_START",
  sessionUnitPriceVnd: null,
  monthlyAmountVnd: 600000,
  programTotalVnd: null,
  programLabel: null,
  expectedSessions: null,
  chargeExcusedAbsence: null,
  chargeUnexcusedAbsence: null,
  fixedFeeAbsenceRule: "KEEP_AGREED_AMOUNT",
  publicTerms: null,
  status: "ACTIVE",
  periodState: "CURRENT",
  updatedAt: "2026-11-01T00:00:00Z",
  cancelledAt: null,
  billedThrough: null,
  hasInvoices: false,
  version: 0,
  sourceType: "CUSTOM",
  sourcePolicyVersion: null,
  internalNote: null,
  changeReason: null,
  replacementId: null,
  canReplace: true,
  canEnd: true,
  canCancel: false,
};

it.each([
  ["2026-11-20", null, "2026-11-20"],
  ["2026-10-25", null, "2026-11-01"],
  ["2026-11-20", "2026-12-31", "2027-01-01"],
  ["2026-11-20", "2026-11-17", "2026-11-20"],
])("uses the latest permitted date for today %s and billed through %s", (today, billedThrough, expected) => {
  expect(tuitionChangeMinimum({ ...agreement, billedThrough }, today)).toBe(expected);
});

it("formats amounts in Vietnamese đồng without fractional digits", () => {
  expect(moneyVnd(1250000).replace(/\s/g, " ")).toBe("1.250.000 ₫");
});
