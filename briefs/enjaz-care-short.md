# Brief: Enjaz Care, one short counter task

Read AGENT_BRIEF.md first: its tools, rules and final report files all apply.
Only the mission changes, and it is deliberately short: finish it in about 20
actions, then write the report even if something was blocked.

The app is «إنجاز» (Enjaz Care): an Arabic right-to-left app that builds a
patient's account statement of drugs and supplies and prints it on A4
landscape. No login, no server, everything on the phone. Tabs: «بيانات الكشف»
(patient), «المميزة» (favourites), «الأصناف» (catalogue), «إدخال صوتي» (voice),
«الطباعة» (print).

1. In «بيانات الكشف» fill: اسم المريض = «مريض تجريبي», رقم التذكرة = «12345»,
   تاريخ الدخول = today, الطبيب المعالج = «د. أحمد». Screenshot after each field.
2. Go to «المميزة» and add two items with quantities 2 and 3.
3. Go to «الطباعة» and look at the preview. Screenshot it. Do not try to print.
4. Stop there and write `results/<persona>/report.md` and `findings.json` now.

What to look at, in this order:
- Arabic right-to-left: cut or overlapping text, numbers or dates reversed, the
  keyboard hiding the field or the button you need next.
- The statement preview: header, table, totals, does it fit the page.
- Anything that made you hesitate or tap twice.

Quote Arabic labels exactly as they appear. Do not explore the other tabs.
