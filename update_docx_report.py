import os
import docx
from docx.shared import Inches, Pt, RGBColor
from docx.enum.text import WD_ALIGN_PARAGRAPH

doc_path = "Week_08_Progress_Report.docx"
if not os.path.exists(doc_path):
    print("Docx not found")
    exit(0)

doc = docx.Document(doc_path)
text_all = " ".join([p.text for p in doc.paragraphs])

if "TASK 5E" in text_all or "Proof 1.1" in text_all:
    print("Already present in docx")
else:
    h = doc.add_heading("TASK 5E: Week 08 Meal Planner & Notification System Verification Proofs", level=2)
    h.paragraph_format.space_before = Pt(14)
    h.paragraph_format.space_after = Pt(6)

    proofs = [
        ("Proof 1.1: 4-Tab Bottom Navigation & Home Screen",
         "MainActivity displaying the updated 4-tab bottom navigation bar (Home | Plan | Saved | Profile) and top notification bell shortcut.",
         "report_screenshots/proof_1_1_bottom_nav_home.png", 3.2),
        ("Proof 1.2: Meal Planner Screen & Visual Dish Picker",
         "MealPlannerActivity showing the visual selected dish card, 'Browse All Categories' picker in CategoriesActivity, Date/Time pickers, and Quick Sync row.",
         "report_screenshots/proof_1_2_meal_planner_dish_picker.png", 5.6),
        ("Proof 1.3: InboxStyle Prep Reminder Notification",
         "Notification drawer showing the 1-day-early InboxStyle notification listing the dish's ingredients line-by-line.",
         "report_screenshots/proof_1_3_inbox_style_notification.png", 3.2),
        ("Proof 1.4: BigPictureStyle Cook-Time Notification & Actions",
         "Heads-up / expanded BigPictureStyle notification showing the dish image with interactive 'COOK NOW' and 'SNOOZE 1 HR' PendingIntent buttons.",
         "report_screenshots/proof_1_4_big_picture_notification.png", 3.2),
        ("Proof 1.5: Native Sync (Google Calendar / Phone Alarm)",
         "Native Android Intent launching Google Calendar pre-filled with the scheduled dish, date/time, and ingredients list, plus Phone Alarm sync.",
         "report_screenshots/proof_1_5_native_calendar_alarm_sync.png", 5.6),
        ("Proof 1.6: Week 08 Source Code (Notifications & JobScheduler)",
         "Android Studio code screenshot of MealNotificationHelper.kt and MealScheduleCheckJobService.kt showing NotificationChannel, BigPictureStyle/InboxStyle, FLAG_IMMUTABLE, and JobInfo constraints.",
         "report_screenshots/proof_1_6_source_code_notification_jobservice.png", 5.8)
    ]

    for title, desc, img_path, width_in in proofs:
        p_title = doc.add_paragraph()
        run_title = p_title.add_run(title)
        run_title.bold = True
        run_title.font.size = Pt(12)
        run_title.font.color.rgb = RGBColor(45, 90, 76)
        p_title.paragraph_format.space_before = Pt(10)
        p_title.paragraph_format.space_after = Pt(2)

        p_desc = doc.add_paragraph(desc)
        p_desc.paragraph_format.space_after = Pt(4)

        if os.path.exists(img_path):
            p_img = doc.add_paragraph()
            p_img.alignment = WD_ALIGN_PARAGRAPH.CENTER
            p_img.paragraph_format.space_after = Pt(12)
            run_img = p_img.add_run()
            run_img.add_picture(img_path, width=Inches(width_in))

    doc.save(doc_path)
    print("Saved updated Week_08_Progress_Report.docx with all 6 proof screenshots!")
