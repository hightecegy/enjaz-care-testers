# Brief: Enjaz Care, the pharmacy counter statement app

Read AGENT_BRIEF.md first: its tools, rules and final report files all apply.
Only the mission changes.

The app is «إنجاز» (Enjaz Care): an Arabic, right-to-left Android app used at a
hospital pharmacy counter to build a patient's account statement of drugs and
medical supplies («كشف حساب الأدوية و المستلزمات الطبية») and print it on A4
landscape. Everything is stored on the phone: no server, no login, no network.
The item catalogue ships inside the app (about 300 items, with prices).

Screens (bottom tabs, all Arabic):
- «بيانات الكشف»: patient header — اسم المريض، رقم التذكرة، تاريخ الدخول،
  تاريخ الخروج، التشخيص، الطبيب المعالج، اسم الصيدلي / التوقيع.
- «المميزة»: a short list of frequently used items, added with one tap.
- «الأصناف»: search the catalogue and add an item with a quantity.
- «إدخال صوتي»: say an item and a quantity out loud, for example
  «سرنجة 1 سم عدد 3». One clear match is added directly; otherwise the app
  offers the nearest items to pick from.
- «الطباعة»: preview of the statement, then print or save as PDF.

Mission:
1. Fill the patient header the way a clerk does at the counter. Use a made-up
   name such as «مريض تجريبي», never a real patient.
2. Add 4 to 6 items: some from «الأصناف», some from «المميزة», and one through
   «إدخال صوتي». Speech recognition may not work on an emulator: say so and
   move on instead of reporting it as an app bug.
3. Change a quantity, remove one item, and check that the total follows.
4. Open «الطباعة», look at the preview, and try print and save as PDF. There is
   no printer on an emulator: judge the preview and the PDF, and say what you
   could not do.
5. Save the statement, start a new one, and reopen the saved one if the app
   offers that.

What matters most for this app:
- Arabic right-to-left layout: cut or overlapping text, numbers and dates the
  wrong way round, arrows pointing the wrong way, mixed Latin and Arabic.
- The printed statement: header, table, totals, and whether it fits A4
  landscape.
- A counter clerk's speed: how many taps it takes to add one item, whether the
  keyboard hides the field or the button, and what happens when a search finds
  nothing or a quantity is wrong.
- Large text sizes on a small, cheap phone: these are the phones used at the
  counter.

Report in English as AGENT_BRIEF.md says, but quote the Arabic labels exactly
as they appear on screen.

Note on this test build: the «الأسعار من السيرفر» screen (sharing the price
list from a server) has no server configured in this build, so it will say it
is not set up. That is expected: mention it only if it crashes, blocks the app,
or confuses you, not as "the feature is broken".
