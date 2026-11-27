import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import test from "node:test";
import * as web from "../implementation/web/index.ts";
import {
  DEFAULT_SETTINGS, LONGEST_LEAD_MINUTES, MAXIMUM_REMINDERS, installedSettings, leadMinutes, reminderId, reminderPlan, settingsFrom,
  type PlannedReminder, type ReminderBooking,
} from "../implementation/web/index.ts";
import { importRendered, placeholders, render } from "./render.ts";
import { upcomingReminders } from "../examples/consumer.ts";

type Fixture = {
  plans: { name: string; now: string; leadMinutes: number[]; bookings: { id: string; status: string; startsAt: string }[];
    plan: { id: string; bookingId: string; minutes: number; at: string }[] }[];
  settings: { name: string; raw: Record<string, string>; settings: { firstLeadMinutes: number; secondLeadMinutes: number } | null; leadMinutes?: number[] }[];
  reminderIds: [string, number, string][];
};
const fixture: Fixture = JSON.parse(readFileSync(new URL("./fixtures/reminder-plans.json", import.meta.url), "utf8"));
const webTemplate = new URL("../implementation/web/settings.ts", import.meta.url);
const swiftTemplate = new URL("../implementation/apple/Sources/BookingRemindersRawSettings.swift", import.meta.url);
const kotlinTemplate = new URL("../implementation/android/src/main/java/com/clodhub/reminders/Settings.kt", import.meta.url);
const SETTINGS = ["firstLeadMinutes", "secondLeadMinutes"];
const at = (text: string) => new Date(text);
const plain = (plan: PlannedReminder[]) => plan.map((item) => ({ ...item, at: item.at.toISOString() }));

test("the entry module exports the plan and the settings only", () => {
  assert.deepEqual(Object.keys(web).sort(), ["DEFAULT_SETTINGS", "LONGEST_LEAD_MINUTES", "MAXIMUM_REMINDERS", "installedSettings", "leadMinutes", "reminderId",
    "reminderPlan", "settingsFrom"]);
  assert.equal(MAXIMUM_REMINDERS, 60);
  assert.equal(LONGEST_LEAD_MINUTES, 28 * 24 * 60);
});

test("the three settings templates name the declared settings and render to the defaults", async () => {
  for (const template of [webTemplate, swiftTemplate, kotlinTemplate]) assert.deepEqual(placeholders(template), SETTINGS, template.pathname);
  const values = { firstLeadMinutes: 1440, secondLeadMinutes: 120 };
  const rendered = await importRendered<{ rawSettings: Record<string, string> }>(webTemplate, values);
  assert.deepEqual(rendered.rawSettings, { firstLeadMinutes: "1440", secondLeadMinutes: "120" });
  assert.deepEqual(settingsFrom(rendered.rawSettings), DEFAULT_SETTINGS);
  assert.deepEqual(installedSettings(), DEFAULT_SETTINGS);
  // Every placeholder sits inside double quotes, so the Swift and Kotlin sources compile before installation too.
  assert.match(render(swiftTemplate, { firstLeadMinutes: 2880, secondLeadMinutes: 0 }), /"firstLeadMinutes": "2880",\n {4}"secondLeadMinutes": "0",/);
  assert.match(render(kotlinTemplate, { firstLeadMinutes: 2880, secondLeadMinutes: 0 }), /"firstLeadMinutes" to "2880",\n {4}"secondLeadMinutes" to "0",/);
});

test("settings from the shared fixtures; numbers are taken as they are", () => {
  for (const item of fixture.settings) {
    if (item.settings === null) assert.throws(() => settingsFrom(item.raw), RangeError, item.name);
    else {
      assert.deepEqual(settingsFrom(item.raw), item.settings, item.name);
      assert.deepEqual(leadMinutes(settingsFrom(item.raw)), item.leadMinutes, item.name);
    }
  }
  assert.deepEqual(settingsFrom({ firstLeadMinutes: 30, secondLeadMinutes: 0 }), { firstLeadMinutes: 30, secondLeadMinutes: 0 });
  for (const bad of [{ firstLeadMinutes: 1.5 }, { secondLeadMinutes: -10 }, { firstLeadMinutes: "" }, { firstLeadMinutes: true }]) {
    assert.throws(() => settingsFrom(bad), RangeError, JSON.stringify(bad));
  }
});

test("reminder plans from the shared fixtures", () => {
  assert.ok(fixture.plans.length >= 10);
  for (const item of fixture.plans) {
    const bookings: ReminderBooking[] = item.bookings.map((booking) => ({ ...booking, startsAt: at(booking.startsAt) }));
    assert.deepEqual(plain(reminderPlan(bookings, item.leadMinutes, at(item.now))), item.plan, item.name);
  }
});

test("reminder ids from the shared fixtures, and their limits", () => {
  for (const [bookingId, minutes, id] of fixture.reminderIds) assert.equal(reminderId(bookingId, minutes), id);
  for (const [bookingId, minutes] of [["", 120], ["a", 0], ["a", 1.5], ["a", LONGEST_LEAD_MINUTES + 1]] as const) {
    assert.throws(() => reminderId(bookingId, minutes), RangeError, `${bookingId} ${minutes}`);
  }
});

test("the plan refuses what only a programming mistake gives, and leaves its arguments alone", () => {
  const now = at("2027-02-20T10:00:00.000Z");
  const booking: ReminderBooking = { id: "6a1f00000000000000000003", status: "confirmed", startsAt: at("2027-03-01T08:00:00.000Z") };
  for (const leads of [[0], [-120], [1.5], [LONGEST_LEAD_MINUTES + 1]]) assert.throws(() => reminderPlan([booking], leads, now), RangeError, String(leads));
  assert.throws(() => reminderPlan([booking], [120], new Date("soon")), RangeError);
  assert.throws(() => reminderPlan([{ ...booking, startsAt: new Date(Number.NaN) }], [120], now), RangeError);
  assert.throws(() => reminderPlan([{ ...booking, id: "" }], [120], now), RangeError);
  assert.throws(() => reminderPlan([{ ...booking, startsAt: "2027-03-01T08:00:00.000Z" as unknown as Date }], [120], now), RangeError);
  assert.throws(() => reminderPlan(booking as unknown as ReminderBooking[], [120], now), RangeError);
  const bookings = [booking];
  const leads = [1440, 120];
  const plan = reminderPlan(bookings, leads, now);
  assert.equal(plan.length, 2);
  plan[0].at.setTime(0);
  assert.deepEqual(bookings, [booking]);
  assert.equal(booking.startsAt.toISOString(), "2027-03-01T08:00:00.000Z");
  assert.deepEqual(leads, [1440, 120]);
});

test("the example builds Example Studio's reminders in the customer's language", () => {
  const reminders = upcomingReminders([
    { id: "6a1f00000000000000000003", status: "confirmed", startsAt: "2027-03-01T08:00:00.000Z" },
    { id: "6a1f00000000000000000005", status: "cancelled", startsAt: "2027-03-02T08:00:00.000Z" },
  ], at("2027-02-20T10:00:00.000Z"), "es");
  assert.deepEqual(reminders.map((item) => [item.id, item.at.toISOString(), item.body]), [
    ["booking-6a1f00000000000000000003-1440", "2027-02-28T08:00:00.000Z", "Mañana a las 09:00"],
    ["booking-6a1f00000000000000000003-120", "2027-03-01T06:00:00.000Z", "Hoy a las 09:00"],
  ]);
});
