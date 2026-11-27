import { leadMinutes, reminderPlan, settingsFrom, type ReminderBooking } from "../implementation/web/index.ts";

// Bookings as Example Studio's server answers them: instants are UTC text.
export type BookingAnswer = { id: string; status: string; startsAt: string };

// The reminders an app would schedule for these bookings, each with the text it shows in the customer's language.
export function upcomingReminders(answers: readonly BookingAnswer[], now: Date, language: "en" | "es") {
  const bookings: ReminderBooking[] = answers.map((answer) => ({ id: answer.id, status: answer.status, startsAt: new Date(answer.startsAt) }));
  const settings = settingsFrom({ firstLeadMinutes: "1440", secondLeadMinutes: "120" });
  const time = (at: Date) => new Intl.DateTimeFormat(language, { hour: "2-digit", minute: "2-digit", timeZone: "Europe/Madrid" }).format(at);
  return reminderPlan(bookings, leadMinutes(settings), now).map((reminder) => {
    const start = bookings.find((booking) => booking.id === reminder.bookingId)!.startsAt;
    const when = reminder.minutes >= 1440 ? (language === "es" ? "Mañana" : "Tomorrow") : (language === "es" ? "Hoy" : "Today");
    return { id: reminder.id, at: reminder.at, title: "Example Studio", body: `${when} ${language === "es" ? "a las" : "at"} ${time(start)}` };
  });
}
