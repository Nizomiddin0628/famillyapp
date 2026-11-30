"""10 ready-made tasks for parents themselves (plan task 40): small things done together with the child."""
from django.db import migrations

# (category, Uzbek, Russian, English)
TEMPLATES = [
    ("family", "Bola bilan 20 daqiqa kitob o'qish", "Почитать с ребёнком 20 минут", "Read with your child for 20 minutes"),
    ("family", "Telefonsiz oilaviy kechki ovqat", "Семейный ужин без телефонов", "Family dinner without phones"),
    ("sport", "Bola bilan 30 daqiqa sayr qilish", "Прогулка с ребёнком 30 минут", "A 30-minute walk with your child"),
    ("family", "Bolani aniq ishi uchun maqtash", "Похвалить ребёнка за конкретное дело", "Praise your child for something specific"),
    ("family", "Bola bilan stol o'yini o'ynash", "Сыграть с ребёнком в настольную игру", "Play a board game with your child"),
    ("study", "Uy vazifasini bola bilan birga ko'rib chiqish", "Разобрать домашнее задание вместе", "Go through homework together"),
    ("sport", "Birga 15 daqiqa badantarbiya", "Зарядка вместе 15 минут", "15 minutes of exercise together"),
    ("family", "Bolaning kuni haqida suhbatlashish", "Поговорить с ребёнком о его дне", "Talk with your child about their day"),
    ("home", "Birga ovqat tayyorlash", "Приготовить еду вместе", "Cook together"),
    ("family", "Uxlashdan oldin ertak aytib berish", "Рассказать сказку перед сном", "Tell a bedtime story"),
]


def add_templates(apps, schema_editor):
    TaskTemplate = apps.get_model("tasks", "TaskTemplate")
    for order, (category, uz, ru, en) in enumerate(TEMPLATES, start=1):
        TaskTemplate.objects.update_or_create(
            audience="parent",
            title_en=en,
            defaults={
                "category": category,
                "title_uz": uz,
                "title_ru": ru,
                "points": 0,
                "bonus_minutes": 0,
                "requires_photo": False,
                "sort_order": order * 10,
                "is_active": True,
            },
        )


class Migration(migrations.Migration):
    dependencies = [("tasks", "0003_child_templates")]

    operations = [migrations.RunPython(add_templates, migrations.RunPython.noop)]
