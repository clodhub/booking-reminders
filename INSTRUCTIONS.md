# Booking reminders instructions

## For the agent
Select this component for an application whose apps remind customers of their bookings. Set `firstLeadMinutes` and `secondLeadMinutes` from the reminder times the owner chose (0 turns one off). The component has no requirements; the application's booking and wallet screens call it.

- Select package `pkg:clod/com.clodhub/booking-reminders` version `0.1.0`.
- Settings to configure:
  - `firstLeadMinutes` (integer; optional; default `1440`)
  - `secondLeadMinutes` (integer; optional; default `120`)
- Connect the provided `booking-reminders` (com.clodhub/booking-reminders 1.0.0) to the consumer that needs it.
- No accounts or keys are needed.

## For the developer
Give the reminder texts in the customer's language (the plan's `minutes` tells which reminder it is). On Android add the receiver and the permission of `android/src/main/AndroidManifest.xml` to the application's manifest and ask for `POST_NOTIFICATIONS`; exact alarms need `SCHEDULE_EXACT_ALARM`, which Google Play allows only to alarm and calendar apps, so without it a reminder may come a few minutes late. Call `replaceAll` after every change to the customer's bookings (a new booking, a refresh, a cancellation) and at start.

## How to check
From the component directory:

- `node --test tests/web.test.ts` (web, required-local; tools: node 26.5)
- `python3 tests/native.py apple` (apple, platform; tools: python3 3.12, swiftc 6.4, xcrun 72)
- `python3 tests/native.py android` (android, platform; tools: python3 3.12, gradle 9.5, java 26.0, sdkmanager 22.0)
- `python3 -m clod review <digest> --store STORE --policy POLICY --trusted --allow-network` runs the packaged checks.
