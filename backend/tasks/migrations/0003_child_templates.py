"""20 ready-made child tasks in Uzbek, Russian and English (plan task 20).

Staff can edit, hide or add templates in the admin. Running this again only updates these 20
(found by their English title), so edits to other templates are never touched.
"""
from django.db import migrations

# (category, Uzbek, Russian, English, points, bonus minutes, needs a photo)
TEMPLATES = [
    ("home", "Xonani yig'ishtirish", "Убрать свою комнату", "Tidy your room", 10, 15, True),
    ("home", "O'rinni yig'ishtirish", "Заправить кровать", "Make your bed", 5, 10, True),
    ("home", "Idish yuvishga yordam berish", "Помочь помыть посуду", "Help wash the dishes", 10, 15, True),
    ("home", "O'yinchoqlarni joyiga yig'ish", "Убрать игрушки на место", "Put your toys away", 5, 10, True),
    ("home", "Gullarga suv quyish", "Полить цветы", "Water the plants", 5, 10, True),
    ("home", "Kiyimlarni taxlab qo'yish", "Сложить свою одежду", "Fold your clothes", 5, 10, True),
    ("study", "Uy vazifasini bajarish", "Сделать домашнее задание", "Do your homework", 15, 20, True),
    ("study", "20 daqiqa kitob o'qish", "Читать книгу 20 минут", "Read a book for 20 minutes", 10, 15, True),
    ("study", "10 ta yangi inglizcha so'z yodlash", "Выучить 10 новых английских слов", "Learn 10 new English words", 10, 15, True),
    ("study", "Maktab sumkasini yig'ish", "Собрать школьный портфель", "Pack your school bag", 5, 10, True),
    ("study", "She'r yodlash", "Выучить стихотворение", "Learn a poem by heart", 15, 20, False),
    ("study", "Rasm chizish", "Нарисовать рисунок", "Draw a picture", 10, 15, True),
    ("sport", "20 marta o'tirib-turish", "Сделать 20 приседаний", "Do 20 squats", 5, 10, False),
    ("sport", "15 daqiqa badantarbiya", "Зарядка 15 минут", "15 minutes of exercise", 10, 15, False),
    ("sport", "Ochiq havoda 30 daqiqa o'ynash", "Играть на улице 30 минут", "Play outside for 30 minutes", 10, 15, True),
    ("hygiene", "Ertalab va kechqurun tish yuvish", "Чистить зубы утром и вечером", "Brush your teeth morning and evening", 5, 10, False),
    ("hygiene", "Ovqatdan oldin qo'l yuvish", "Мыть руки перед едой", "Wash your hands before meals", 5, 5, False),
    ("hygiene", "Cho'milish", "Принять душ", "Take a shower", 5, 10, False),
    ("family", "Dasturxon tuzashga yordam berish", "Помочь накрыть на стол", "Help set the table", 5, 10, True),
    ("family", "Buvi yoki bobosiga qo'ng'iroq qilish", "Позвонить бабушке или дедушке", "Call your grandma or grandpa", 10, 10, False),
]


def add_templates(apps, schema_editor):
    TaskTemplate = apps.get_model("tasks", "TaskTemplate")
    for order, (category, uz, ru, en, points, bonus, photo) in enumerate(TEMPLATES, start=1):
        TaskTemplate.objects.update_or_create(
            audience="child",
            title_en=en,
            defaults={
                "category": category,
                "title_uz": uz,
                "title_ru": ru,
                "points": points,
                "bonus_minutes": bonus,
                "requires_photo": photo,
                "sort_order": order * 10,
                "is_active": True,
            },
        )


class Migration(migrations.Migration):
    dependencies = [("tasks", "0002_bonus_date")]

    operations = [migrations.RunPython(add_templates, migrations.RunPython.noop)]
