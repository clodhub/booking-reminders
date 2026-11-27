import { rawSettings } from "./settings.ts";

// A booking reduced to what a reminder needs.
export type ReminderBooking = { id: string; status: string; startsAt: Date };
export type PlannedReminder = { id: string; bookingId: string; minutes: number; at: Date };
export type BookingRemindersSettings = { firstLeadMinutes: number; secondLeadMinutes: number };

// iOS keeps at most 64 pending local notifications for an app; the plan leaves four for the application's own.
export const MAXIMUM_REMINDERS = 60;
// The longest lead time: four weeks.
export const LONGEST_LEAD_MINUTES = 40_320;
const MINUTE = 60_000;

function instant(value: unknown, name: string): number {
  if (!(value instanceof Date) || Number.isNaN(value.getTime())) throw new RangeError(`${name} is a valid Date`);
  return value.getTime();
}

const byCodeUnits = (a: string, b: string) => (a < b ? -1 : a > b ? 1 : 0);

/** The notification id of one reminder: booking-<booking id>-<minutes before the start>. */
export function reminderId(bookingId: string, minutes: number): string {
  if (typeof bookingId !== "string" || bookingId === "") throw new RangeError("bookingId is a non-empty string");
  if (!Number.isInteger(minutes) || minutes < 1 || minutes > LONGEST_LEAD_MINUTES) throw new RangeError(`minutes is a whole number from 1 to ${LONGEST_LEAD_MINUTES}`);
  return `booking-${bookingId}-${minutes}`;
}

/**
 * The reminders to schedule now: one per confirmed booking and lead time, at the start less the lead time. Times not
 * after `now` and bookings in any other state are left out; a booking id given twice counts once (the first). The
 * soonest MAXIMUM_REMINDERS come back in time order, ties in reminder id order.
 */
export function reminderPlan(bookings: readonly ReminderBooking[], leadMinutes: readonly number[], now: Date): PlannedReminder[] {
  const current = instant(now, "now");
  if (!Array.isArray(bookings)) throw new RangeError("bookings is an array");
  if (!Array.isArray(leadMinutes)) throw new RangeError("leadMinutes is an array");
  const leads: number[] = [];
  for (const minutes of leadMinutes) {
    if (!Number.isInteger(minutes) || minutes < 1 || minutes > LONGEST_LEAD_MINUTES) {
      throw new RangeError(`each lead time is a whole number of minutes from 1 to ${LONGEST_LEAD_MINUTES}`);
    }
    if (!leads.includes(minutes)) leads.push(minutes);
  }
  const seen = new Set<string>();
  const plan: PlannedReminder[] = [];
  for (const booking of bookings) {
    if (typeof booking?.id !== "string" || booking.id === "") throw new RangeError("every booking has a non-empty id");
    const start = instant(booking.startsAt, `startsAt of booking ${booking.id}`);
    if (seen.has(booking.id)) continue;
    seen.add(booking.id);
    if (booking.status !== "confirmed") continue;
    for (const minutes of leads) {
      const at = start - minutes * MINUTE;
      if (at > current) plan.push({ id: reminderId(booking.id, minutes), bookingId: booking.id, minutes, at: new Date(at) });
    }
  }
  plan.sort((a, b) => a.at.getTime() - b.at.getTime() || byCodeUnits(a.id, b.id));
  return plan.slice(0, MAXIMUM_REMINDERS);
}

export const DEFAULT_SETTINGS: BookingRemindersSettings = { firstLeadMinutes: 1440, secondLeadMinutes: 120 };

// A value still in its {{name}} form (the source, before installation renders it) takes the default.
const unrendered = (value: unknown) => typeof value === "string" && /^\{\{[A-Za-z][A-Za-z0-9_.-]*\}\}$/.test(value);

function setting(raw: Record<string, unknown>, name: keyof BookingRemindersSettings): number {
  const given = raw[name];
  const value = given === undefined || unrendered(given) ? DEFAULT_SETTINGS[name] : typeof given === "string" && /^\d+$/.test(given) ? Number(given) : given;
  if (typeof value !== "number" || !Number.isInteger(value) || value < 0 || value > LONGEST_LEAD_MINUTES) {
    throw new RangeError(`${name} is a whole number of minutes from 0 (no reminder) to ${LONGEST_LEAD_MINUTES}`);
  }
  return value;
}

/** Converts and checks raw settings (text as rendered, or numbers); throws RangeError for a value out of range. */
export function settingsFrom(raw: Partial<Record<keyof BookingRemindersSettings, unknown>>): BookingRemindersSettings {
  return { firstLeadMinutes: setting(raw, "firstLeadMinutes"), secondLeadMinutes: setting(raw, "secondLeadMinutes") };
}

export const installedSettings = (): BookingRemindersSettings => settingsFrom(rawSettings);

/** The lead times the settings ask for, first then second, without 0 (off) and without a repeat. */
export function leadMinutes(settings: BookingRemindersSettings): number[] {
  const result: number[] = [];
  for (const minutes of [settings.firstLeadMinutes, settings.secondLeadMinutes]) {
    if (minutes > 0 && !result.includes(minutes)) result.push(minutes);
  }
  return result;
}
