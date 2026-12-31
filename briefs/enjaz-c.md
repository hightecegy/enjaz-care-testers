# Brief C: Enjaz Care — layout under stress (large text, small phone, numbers)

Read AGENT_BRIEF.md first: its tools, rules and final report files all apply.
Only the mission changes.

«إنجاز» (Enjaz Care) is an Arabic, right-to-left Android app for a hospital
pharmacy counter. Your phone is set up for stress: a large font, a small
screen, or both. Your job is to find every place where the layout breaks.

Tabs at the bottom: «بيانات الكشف»، «المميزة»، «الأصناف»، «إدخال صوتي»،
«الطباعة»، plus «المزيد» for the side menu.

Mission:

1. Look at the header and the tab bar first. Are all tab labels readable? Does
   any label wrap, overlap, or get cut at the edge? Does the footer line
   («جميع الحقوق محفوظة · Hightec © 2026») fit?
2. On «بيانات الكشف», fill the fields with made-up data and check every label,
   the date fields, and the statement-type switch (three types: «كشف حساب
   عادي»، «غير القادرين»، «فاتورة نفقة الدولة»). Does the keyboard hide the
   field you are typing in, or the button you need next?
3. On «الأصناف», search and add several items. Then set a big quantity (for
   example 1234) on one item and check how the quantity and the amount are
   drawn: do the Arabic-Indic numbers fit, does the total stay readable, does
   anything overlap? Then delete an item and watch the message.
4. On «المميزة», check that the item cards and the fixed save button do not
   cover each other, and that the last card can be reached.
5. On «الطباعة», look at the preview of a statement with several items and
   check that the table, the totals and the numbers are readable and that
   nothing is cut off.
6. Open «المزيد» and walk the side menu: are the labels readable and tappable?

What matters most here:
- Cut, overlapping or unreachable text at a large font size and on a small
  screen. Name the screen and the exact label every time.
- Arabic-Indic numbers (٠١٢٣٤٥٦٧٨٩) and whether they stay inside their boxes.
- Empty fields: do they show a clear placeholder, or nothing at all?
- Touch targets that are too small to hit with a thumb.

Report in English as AGENT_BRIEF.md says, but quote the Arabic labels exactly
as they appear on screen.

Hard rules:
- Made-up data only. No real patient name or number.
- Do not press «ارفع على موقع المجالس», do not log in anywhere, do not publish
  prices.
- Speech recognition may not work on an emulator; that is expected.
