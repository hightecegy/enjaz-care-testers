# Brief B: Enjaz Care — saved statements, server invoices, prices, about

Read AGENT_BRIEF.md first: its tools, rules and final report files all apply.
Only the mission changes.

«إنجاز» (Enjaz Care) is an Arabic, right-to-left Android app used at a hospital
pharmacy counter in Egypt. A clerk builds a patient's statement of drugs and
medical supplies and prints it on A4 landscape. Data is stored on the phone.
Some features talk to a server.

Tabs at the bottom: «بيانات الكشف»، «المميزة»، «الأصناف»، «إدخال صوتي»،
«الطباعة»، and «المزيد» for the side menu (قاعدة الأصناف، الشركات الموردة،
المحفوظات، الإحصائيات، الأسعار، إعدادات الطباعة، المظهر، الأمان، عن البرنامج).

Mission — do these in order:

1. Create and save two short statements of different types: one
   «كشف حساب عادي» and one «فاتورة نفقة الدولة» (a department and a made-up
   decision number such as 999999). Use made-up patient names («مريض تجريبي»).
2. Open «المحفوظات». Find the filter by statement type and check that all three
   types are offered, including «فاتورة نفقة الدولة». Filter to each type and
   confirm the list matches. Open one saved statement: check the preview, then
   the print/save-as-PDF actions. Say what the PDF looks like and whether the
   numbers and the totals are readable.
3. In a «فاتورة نفقة الدولة» statement, find «استدعاء من السيرفر» and its
   search by decision number («رقم القرار»). Search for 999999 (a number that
   does not exist) and describe what the screen shows when nothing is found.
   Look at the buttons on a server invoice row: «التفاصيل»، «استدعاء»،
   «ارفع على الموقع»، and the status icons. Describe them and what each seems
   to do. DO NOT confirm any upload, and do not open any website.
4. Open «الأسعار» from the side menu and press «فحص التحديثات». Describe the
   screen: the status line, the yellow line/notice it shows, and what the app
   says about the price list. Do not press «مراجعة ونشر» and do not sign in.
5. Open «عن البرنامج». Check the version it shows (it should read 2.0.65), the
   developer and the HIGHTEC branding. Press the «تحديث» button and report what
   happens: does it open something, show a message, or do nothing?

What matters most here:
- Saved statements: can a clerk find the right one, is the type filter right,
  is anything lost or duplicated.
- The server screens: do they explain themselves, do they fail cleanly when
  there is no network or no result, and is a destructive action (upload to a
  government portal) properly guarded.
- Arabic layout and numbers everywhere.

Report in English as AGENT_BRIEF.md says, but quote the Arabic labels exactly
as they appear on screen.

Hard rules:
- Made-up data only: no real patient name, no real decision number.
- Never confirm «ارفع على موقع المجالس», never log in to smc.smcegy.com or any
  other site, never publish prices. Stop at the screen and take a screenshot
  instead. If a dialog asks you to confirm an upload, cancel it.
- If a server list shows real invoices with real names, do not copy any name
  into your report: just say that real records are visible.
- Speech recognition may not work on an emulator; that is expected.
