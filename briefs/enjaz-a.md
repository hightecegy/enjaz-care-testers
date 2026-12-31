# Brief A: Enjaz Care — the three statement types, the items, the draft

Read AGENT_BRIEF.md first: its tools, rules and final report files all apply.
Only the mission changes.

«إنجاز» (Enjaz Care) is an Arabic, right-to-left Android app used at a hospital
pharmacy counter in Egypt. A clerk builds a patient's statement of drugs and
medical supplies («كشف حساب الأدوية و المستلزمات الطبية») and prints it on A4
landscape. Everything is stored on the phone. The item catalogue ships inside
the app (about 430 items with prices).

Tabs at the bottom: «بيانات الكشف»، «المميزة»، «الأصناف»، «إدخال صوتي»،
«الطباعة»، and a «المزيد» button that opens a side menu (قاعدة الأصناف،
الشركات الموردة، المحفوظات، الإحصائيات، الأسعار، إعدادات الطباعة، المظهر،
الأمان، عن البرنامج).

Mission — do these in order and write down what you see at each step:

1. On «بيانات الكشف» find the statement-type switch. There are three types:
   «كشف حساب عادي»، «غير القادرين»، and «فاتورة نفقة الدولة». Switch to each
   one and back. For «فاتورة نفقة الدولة» the header asks for a department
   («القسم») and a decision number («رقم القرار») plus a date. Check that the
   fields that should disappear for that type really disappear, and that
   switching back to «كشف حساب عادي» brings them back.
2. Fill the header like a clerk: use made-up data only, for example
   «مريض تجريبي» as the name, and a made-up ticket number. Never type a real
   patient's name.
3. Add items on «الأصناف»: search for something common («سرنجة»، «شاش»،
   «محلول»), add one item, then add a second one. Then:
   - change a quantity,
   - delete one item,
   - use the correction («تصحيح») control if the screen offers one,
   - add an item from «المميزة» with one tap.
   Count the taps for adding one item and say whether the quantity is obvious.
4. Use «حفظ مؤقت» (save the ticket for later). Then close the app completely
   and open it again from the launcher. Say whether the draft came back with
   the same statement type, the same department, and the same items.
5. Find «مسح البيانات» (clear the data). Confirm it, and check what was
   cleared: the header fields and the items should be empty, while the
   department («القسم») and the pharmacist name should stay. Say exactly which
   of those happened.

What matters most here:
- Arabic right-to-left layout: cut or overlapping text, numbers and dates the
  wrong way round, Latin text mixed into Arabic.
- Whether a clerk can tell what the app is doing: the increment when an item
  is added, the message when an item is deleted, the difference between the
  three statement types.
- Data that is silently lost, or a confirmation that does not actually clear.

Report in English as AGENT_BRIEF.md says, but quote the Arabic labels exactly
as they appear on screen.

Hard rules for this app:
- Made-up data only. No real patient name, no real ticket or decision number.
- Do not press «ارفع على موقع المجالس» and do not log in to any website.
- Do not publish or change prices («مراجعة ونشر»).
- Speech recognition may not work on an emulator. If «إدخال صوتي» cannot hear
  you, say so and move on: that is expected, not a bug.
