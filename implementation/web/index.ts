// The entry module of booking-reminders' web code: the reminder plan and the settings; the website schedules nothing.
export {
  DEFAULT_SETTINGS, LONGEST_LEAD_MINUTES, MAXIMUM_REMINDERS, installedSettings, leadMinutes, reminderId, reminderPlan, settingsFrom,
} from "./reminders.ts";
export type { BookingRemindersSettings, PlannedReminder, ReminderBooking } from "./reminders.ts";
