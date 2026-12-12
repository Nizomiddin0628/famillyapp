"""The parent lessons. Keys never change once shipped, because LessonRead keeps them.

Each lesson takes a few minutes to read: a short intro, four key points and one thing to try today.
The first lessons are free; the rest open with Premium (the plan's all_parent_lessons).
"""

LANGUAGES = ("uz", "ru", "en")

LESSONS = [
    {
        "key": "screen_rules",
        "minutes": 4,
        "ages": "5-14",
        "free": True,
        "uz": {
            "title": "Ekran vaqti qoidasini birga tuzish",
            "intro": "Bola oʻzi qatnashib tuzgan qoidaga koʻproq amal qiladi. Qoidani buyruq emas, kelishuv qiling.",
            "points": [
                "Qoidani tinch paytda tuzing, janjal paytida emas.",
                "Bolaga avval oʻzi taklif berishga imkon bering, keyin chegarani birga belgilang.",
                "Qoida qisqa va aniq boʻlsin: qachon, qancha va qayerda.",
                "Qoidani yozib, koʻrinadigan joyga iling va bir haftadan keyin birga qayta koʻring.",
            ],
            "try": "Bugun kechqurun bolangiz bilan 10 daqiqa oʻtirib, ekran vaqti uchun uchta qoidani birga yozing.",
        },
        "ru": {
            "title": "Правила экранного времени вместе",
            "intro": "Ребёнок охотнее соблюдает правило, в создании которого участвовал. Сделайте правило договорённостью, а не приказом.",
            "points": [
                "Обсуждайте правила в спокойный момент, а не во время ссоры.",
                "Сначала дайте ребёнку предложить свой вариант, потом вместе установите границы.",
                "Правило должно быть коротким и ясным: когда, сколько и где.",
                "Запишите правила, повесьте на видное место и через неделю пересмотрите их вместе.",
            ],
            "try": "Сегодня вечером сядьте с ребёнком на 10 минут и вместе запишите три правила экранного времени.",
        },
        "en": {
            "title": "Making screen-time rules together",
            "intro": "Children follow rules they helped make. Make the rule an agreement, not an order.",
            "points": [
                "Talk about rules at a calm moment, not in the middle of an argument.",
                "Let your child suggest first, then set the limits together.",
                "Keep each rule short and clear: when, how long and where.",
                "Write the rules down, put them where everyone sees them and review them together after a week.",
            ],
            "try": "Tonight, sit with your child for 10 minutes and write three screen-time rules together.",
        },
    },
    {
        "key": "praise_effort",
        "minutes": 3,
        "ages": "3-14",
        "free": True,
        "uz": {
            "title": "Natijani emas, harakatni maqtash",
            "intro": "\"Sen aqllisan\" degan maqtov bolani xatodan qoʻrqitadi. Mehnatni maqtash esa qiyin ishga jur'at beradi.",
            "points": [
                "Nima qilganini aniq ayting: \"Bu masalani uch marta urinib yechding.\"",
                "Xatoni oʻrganishning bir qismi deb tushuntiring.",
                "Boshqa bolalar bilan solishtirmang, kechagi oʻzi bilan solishtiring.",
                "Maqtovni oshirib yubormang: samimiy va qisqa boʻlsin.",
            ],
            "try": "Bugun bolangizni bir marta aniq harakati uchun maqtang, \"zoʻr\" yoki \"aqlli\" soʻzlarisiz.",
        },
        "ru": {
            "title": "Хвалите старание, а не результат",
            "intro": "Похвала «ты умный» учит бояться ошибок. Похвала за старание даёт смелость браться за трудное.",
            "points": [
                "Называйте конкретное действие: «Три попытки — и задача решена!»",
                "Объясняйте, что ошибка — часть учёбы.",
                "Не сравнивайте с другими детьми, сравнивайте со вчерашним днём ребёнка.",
                "Не перехваливайте: похвала должна быть искренней и короткой.",
            ],
            "try": "Сегодня один раз похвалите ребёнка за конкретное усилие, без слов «молодец» и «умница».",
        },
        "en": {
            "title": "Praise the effort, not the result",
            "intro": "\"You're so smart\" teaches a child to fear mistakes. Praising effort gives them the courage to try hard things.",
            "points": [
                "Name what they did: \"You tried that problem three times.\"",
                "Explain that mistakes are part of learning.",
                "Don't compare them with other children; compare with their own yesterday.",
                "Don't overdo it: keep praise short and sincere.",
            ],
            "try": "Today, praise your child once for a specific effort, without the words \"great\" or \"smart\".",
        },
    },
    {
        "key": "name_feelings",
        "minutes": 4,
        "ages": "3-12",
        "free": True,
        "uz": {
            "title": "His-tuygʻularni nomlash",
            "intro": "Bola oʻz hissini nomlay olsa, uni boshqarish osonlashadi. Ota-ona bunga soʻz bilan yordam beradi.",
            "points": [
                "Koʻrganingizni ayting: \"Xafa boʻlganga oʻxshaysan.\"",
                "Hissni inkor qilmang: \"Yigʻlama\" oʻrniga \"Alamli ekan, tushunaman\" deng.",
                "His va xatti-harakatni ajrating: jahl qilish mumkin, urish mumkin emas.",
                "Oʻz hislaringizni ham nomlang, bola sizdan oʻrganadi.",
            ],
            "try": "Bugun bolangiz bilan kun haqida gaplashib, uning bitta hissini birga nomlang.",
        },
        "ru": {
            "title": "Называть чувства словами",
            "intro": "Когда ребёнок может назвать чувство, ему легче с ним справиться. Родитель помогает в этом словами.",
            "points": [
                "Скажите, что видите: «Похоже, тебе обидно».",
                "Не отрицайте чувство: вместо «Не плачь» скажите «Это обидно, понимаю».",
                "Разделяйте чувство и поступок: злиться можно, драться нельзя.",
                "Называйте и свои чувства, ребёнок учится у вас.",
            ],
            "try": "Сегодня поговорите с ребёнком о прошедшем дне и вместе назовите одно его чувство.",
        },
        "en": {
            "title": "Putting feelings into words",
            "intro": "A child who can name a feeling finds it easier to handle. Parents help by lending the words.",
            "points": [
                "Say what you see: \"You look upset.\"",
                "Don't dismiss the feeling: instead of \"Stop crying\", say \"That hurts, I understand.\"",
                "Separate the feeling from the action: being angry is fine, hitting is not.",
                "Name your own feelings too; your child learns from you.",
            ],
            "try": "Today, talk with your child about their day and name one of their feelings together.",
        },
    },
    {
        "key": "homework_help",
        "minutes": 4,
        "ages": "6-14",
        "free": False,
        "uz": {
            "title": "Uy vazifasida yoʻl koʻrsatish",
            "intro": "Vazifani bola oʻrniga qilish uni oʻrgatmaydi. Yaxshisi, savol berib yoʻl koʻrsating.",
            "points": [
                "Har kuni bir xil vaqt va tinch joy ajrating, telefon boshqa xonada tursin.",
                "Javobni aytmang, \"Shartda nima berilgan?\" kabi savol bering.",
                "Katta vazifani kichik qismlarga boʻling va har biridan keyin qisqa tanaffus qiling.",
                "Bahoga emas, tushunganiga qiziqing.",
            ],
            "try": "Bugun bolangiz qiynalganda javob oʻrniga ikkita yoʻnaltiruvchi savol bering.",
        },
        "ru": {
            "title": "Как помогать с домашним заданием",
            "intro": "Если делать задание за ребёнка, он ничему не научится. Лучше направлять вопросами.",
            "points": [
                "Выделите одно и то же время и тихое место, телефон пусть лежит в другой комнате.",
                "Не говорите ответ, спросите: «Что дано в условии?»",
                "Делите большое задание на части и делайте короткие перерывы.",
                "Интересуйтесь пониманием, а не оценкой.",
            ],
            "try": "Сегодня, когда ребёнку будет трудно, вместо ответа задайте два наводящих вопроса.",
        },
        "en": {
            "title": "Guiding homework without doing it",
            "intro": "Doing homework for your child teaches them nothing. Guide them with questions instead.",
            "points": [
                "Keep the same time and a quiet place every day, with the phone in another room.",
                "Don't give the answer; ask \"What does the task tell you?\"",
                "Split a big task into small parts with short breaks between them.",
                "Ask what they understood, not what mark they got.",
            ],
            "try": "Today, when your child gets stuck, ask two guiding questions instead of giving the answer.",
        },
    },
    {
        "key": "sleep_routine",
        "minutes": 3,
        "ages": "3-14",
        "free": False,
        "uz": {
            "title": "Uyqu tartibi",
            "intro": "Yetarli uxlagan bola diqqatliroq va xotirjamroq boʻladi. Tartib kechqurundan boshlanadi.",
            "points": [
                "Har kuni bir vaqtda yotish va turish, dam olish kunlari ham.",
                "Uxlashdan bir soat oldin ekranlarni oʻchiring.",
                "Yotishdan oldin bir xil kichik marosim: yuvinish, kitob, suhbat.",
                "Maktab yoshidagi bolaga odatda 9–11 soat uyqu kerak.",
            ],
            "try": "Bugun yotishdan bir soat oldin hamma ekranlarni oʻchirib, bolangizga kitob oʻqib bering.",
        },
        "ru": {
            "title": "Режим сна",
            "intro": "Выспавшийся ребёнок внимательнее и спокойнее. Режим начинается с вечера.",
            "points": [
                "Ложиться и вставать в одно время каждый день, и в выходные тоже.",
                "Выключайте экраны за час до сна.",
                "Один и тот же короткий ритуал перед сном: умывание, книга, разговор.",
                "Школьнику обычно нужно 9–11 часов сна.",
            ],
            "try": "Сегодня за час до сна выключите все экраны и почитайте ребёнку книгу.",
        },
        "en": {
            "title": "A steady sleep routine",
            "intro": "A well-rested child is calmer and more focused. The routine starts in the evening.",
            "points": [
                "Go to bed and get up at the same time every day, weekends included.",
                "Turn screens off an hour before bed.",
                "Keep the same small ritual before bed: wash, a book, a chat.",
                "School-age children usually need 9 to 11 hours of sleep.",
            ],
            "try": "Tonight, turn off every screen an hour before bed and read your child a book.",
        },
    },
    {
        "key": "online_safety",
        "minutes": 5,
        "ages": "7-14",
        "free": False,
        "uz": {
            "title": "Internetda xavfsizlik",
            "intro": "Taqiqlashdan koʻra tushuntirish ishonchliroq. Bola muammo boʻlsa sizga aytishi kerak.",
            "points": [
                "Notanish odamga ism, manzil, maktab va rasmlarni yubormaslikni tushuntiring.",
                "Parol faqat bola va ota-onada boʻlishini kelishib oling.",
                "\"Nimadir qoʻrqitsa yoki yoqmasa, menga ayt, urishmayman\" deb va'da bering.",
                "Bola koʻradigan saytlar va oʻyinlarni oʻzingiz ham koʻrib chiqing.",
            ],
            "try": "Bugun bolangizdan internetda eng yoqtirgan narsasini koʻrsatishini soʻrang va birga koʻring.",
        },
        "ru": {
            "title": "Безопасность в интернете",
            "intro": "Объяснение надёжнее запрета. Ребёнок должен знать, что может рассказать вам о проблеме.",
            "points": [
                "Объясните, что незнакомым нельзя отправлять имя, адрес, школу и фото.",
                "Договоритесь, что пароли знают только ребёнок и родители.",
                "Пообещайте: «Если что-то пугает или не нравится, скажи мне, ругать не буду».",
                "Сами посмотрите сайты и игры, которыми пользуется ребёнок.",
            ],
            "try": "Сегодня попросите ребёнка показать, что ему больше всего нравится в интернете, и посмотрите вместе.",
        },
        "en": {
            "title": "Staying safe online",
            "intro": "Explaining works better than forbidding. Your child needs to know they can come to you.",
            "points": [
                "Explain that strangers never get their name, address, school or photos.",
                "Agree that passwords are known only to the child and the parents.",
                "Promise: \"If something scares you or feels wrong, tell me. You won't be in trouble.\"",
                "Look at the sites and games your child uses yourself.",
            ],
            "try": "Today, ask your child to show you their favourite thing online and look at it together.",
        },
    },
    {
        "key": "calm_anger",
        "minutes": 4,
        "ages": "3-14",
        "free": False,
        "uz": {
            "title": "Jahl chiqqanda",
            "intro": "Bola jahlini koʻrganda ota-onaning xotirjamligi eng yaxshi namuna. Avval tinchlaning, keyin gaplashing.",
            "points": [
                "Ovozingizni koʻtarmang, past va sekin gapiring.",
                "Bolaga tinchlanish uchun vaqt va joy bering.",
                "Tinchlangandan keyin nima boʻlganini birga muhokama qiling.",
                "Oʻzingiz jahl qilib qoʻysangiz, kechirim soʻrang: bu ham saboq.",
            ],
            "try": "Bugun bolangiz bilan birga \"tinchlanish usuli\"ni tanlang: chuqur nafas, suv ichish yoki 10 gacha sanash.",
        },
        "ru": {
            "title": "Когда ребёнок злится",
            "intro": "Спокойствие родителя — лучший пример для злящегося ребёнка. Сначала успокойтесь, потом говорите.",
            "points": [
                "Не повышайте голос, говорите тихо и медленно.",
                "Дайте ребёнку время и место, чтобы успокоиться.",
                "Когда всё утихнет, вместе обсудите, что произошло.",
                "Если вспылили сами, извинитесь: это тоже урок.",
            ],
            "try": "Сегодня выберите с ребёнком «способ успокоиться»: глубокий вдох, стакан воды или счёт до 10.",
        },
        "en": {
            "title": "When anger takes over",
            "intro": "A calm parent is the best example for an angry child. Calm down first, then talk.",
            "points": [
                "Don't raise your voice; speak low and slow.",
                "Give your child time and space to calm down.",
                "Once things are calm, talk through what happened together.",
                "If you lose your temper, apologise: that is a lesson too.",
            ],
            "try": "Today, pick a \"calm-down trick\" with your child: a deep breath, a glass of water or counting to 10.",
        },
    },
    {
        "key": "chores",
        "minutes": 3,
        "ages": "3-14",
        "free": False,
        "uz": {
            "title": "Yoshiga mos uy yumushlari",
            "intro": "Uy yumushi bolaga mas'uliyat va oʻziga ishonchni oʻrgatadi. Muhimi, yoshiga mos boʻlsin.",
            "points": [
                "3–5 yosh: oʻyinchoqlarni yigʻish, dasturxonga qoshiq qoʻyish.",
                "6–9 yosh: oʻrnini yigʻish, gullarga suv quyish, sumkasini tayyorlash.",
                "10–14 yosh: idish yuvish, chang artish, oddiy ovqat tayyorlash.",
                "Natija mukammal boʻlmasa ham qayta qilmang, birga yaxshilang.",
            ],
            "try": "Bugun bolangizga yoshiga mos bitta doimiy uy yumushini bering va Birga'da vazifa qilib qoʻshing.",
        },
        "ru": {
            "title": "Домашние дела по возрасту",
            "intro": "Домашние дела учат ответственности и уверенности в себе. Главное, чтобы они подходили по возрасту.",
            "points": [
                "3–5 лет: убрать игрушки, разложить ложки на столе.",
                "6–9 лет: заправить кровать, полить цветы, собрать портфель.",
                "10–14 лет: помыть посуду, вытереть пыль, приготовить простую еду.",
                "Если вышло неидеально, не переделывайте сами, улучшайте вместе.",
            ],
            "try": "Сегодня дайте ребёнку одно постоянное дело по возрасту и добавьте его заданием в Birga.",
        },
        "en": {
            "title": "Chores that fit their age",
            "intro": "Chores teach responsibility and self-confidence. The key is that they fit the child's age.",
            "points": [
                "Ages 3–5: put toys away, set spoons on the table.",
                "Ages 6–9: make the bed, water plants, pack their school bag.",
                "Ages 10–14: wash dishes, dust, cook something simple.",
                "If it isn't perfect, don't redo it yourself; improve it together.",
            ],
            "try": "Today, give your child one regular chore that fits their age and add it as a task in Birga.",
        },
    },
    {
        "key": "pocket_money",
        "minutes": 4,
        "ages": "6-14",
        "free": False,
        "uz": {
            "title": "Choʻntak puli va pulni tejash",
            "intro": "Pulni boshqarishni bola kichik summalarda oʻrganadi. Xato qilsa, arzon saboq boʻladi.",
            "points": [
                "Har hafta bir xil kunda, bir xil summa bering.",
                "Pulni uch qismga boʻlishni oʻrgating: sarflash, tejash, sovgʻa uchun.",
                "Bola oʻz pulini xato sarflasa, oʻrniga bermang: bu saboq.",
                "Katta maqsad uchun birga reja tuzing va jamgʻarmani kuzatib boring.",
            ],
            "try": "Bugun bolangiz bilan u yigʻmoqchi boʻlgan bitta narsani tanlang va Birga'da sovgʻa qilib qoʻying.",
        },
        "ru": {
            "title": "Карманные деньги и накопления",
            "intro": "Управлять деньгами ребёнок учится на маленьких суммах. Ошибка здесь — дешёвый урок.",
            "points": [
                "Давайте одну и ту же сумму в один и тот же день недели.",
                "Научите делить деньги на три части: потратить, отложить, на подарок.",
                "Если ребёнок потратил деньги неудачно, не возмещайте: это урок.",
                "Для большой цели составьте план вместе и следите за накоплениями.",
            ],
            "try": "Сегодня выберите с ребёнком одну вещь, на которую он хочет накопить, и добавьте её наградой в Birga.",
        },
        "en": {
            "title": "Pocket money and saving",
            "intro": "Children learn to handle money with small sums. A mistake here is a cheap lesson.",
            "points": [
                "Give the same amount on the same day every week.",
                "Teach them to split money three ways: spend, save, give.",
                "If they spend badly, don't replace the money: that is the lesson.",
                "For a big goal, plan together and track the savings.",
            ],
            "try": "Today, pick one thing your child wants to save for and add it as a reward in Birga.",
        },
    },
    {
        "key": "love_reading",
        "minutes": 3,
        "ages": "3-14",
        "free": False,
        "uz": {
            "title": "Kitob oʻqishni sevdirish",
            "intro": "Kitobni majburlab emas, qiziqtirib sevdirish mumkin. Bola siz oʻqiyotganingizni koʻrishi kerak.",
            "points": [
                "Kitobni bola oʻzi tanlasin, hatto komiks boʻlsa ham.",
                "Har kuni 15–20 daqiqa birga oʻqing yoki ovoz chiqarib oʻqib bering.",
                "Oʻqilgan kitob haqida savol bering: \"Sen boʻlganingda nima qilarding?\"",
                "Uyda kitob koʻrinadigan joyda tursin, oʻzingiz ham oʻqing.",
            ],
            "try": "Bugun kechqurun 15 daqiqa hamma telefonlarni qoʻyib, oilangiz bilan birga kitob oʻqing.",
        },
        "ru": {
            "title": "Как привить любовь к чтению",
            "intro": "Любовь к книгам прививается интересом, а не принуждением. Ребёнок должен видеть, что вы читаете.",
            "points": [
                "Пусть ребёнок сам выбирает книгу, даже если это комикс.",
                "Читайте вместе или вслух 15–20 минут каждый день.",
                "Спрашивайте о прочитанном: «Как лучше поступить на месте героя?»",
                "Держите книги на виду и читайте сами.",
            ],
            "try": "Сегодня вечером на 15 минут отложите все телефоны и почитайте всей семьёй.",
        },
        "en": {
            "title": "Helping them love reading",
            "intro": "A love of books grows from interest, not pressure. Your child needs to see you reading.",
            "points": [
                "Let your child choose the book, even if it's a comic.",
                "Read together or aloud for 15 to 20 minutes every day.",
                "Ask about the story: \"What would you have done?\"",
                "Keep books in sight at home, and read yourself.",
            ],
            "try": "Tonight, put every phone away for 15 minutes and read together as a family.",
        },
    },
    {
        "key": "ten_minutes",
        "minutes": 3,
        "ages": "3-14",
        "free": False,
        "uz": {
            "title": "Kuniga 10 daqiqa tinglash",
            "intro": "Bolaga eng kerakli narsa — toʻliq e'tiboringiz. Kuniga 10 daqiqa ham koʻp narsani oʻzgartiradi.",
            "points": [
                "Telefonni chetga qoʻying va bolaning koʻziga qarab tinglang.",
                "Gapni boʻlmang va darrov maslahat bermang.",
                "\"Bugun nima boʻldi?\" oʻrniga \"Bugun nima kulgili boʻldi?\" deb soʻrang.",
                "Bu vaqtni har kuni bir xil paytda qiling, masalan uxlashdan oldin.",
            ],
            "try": "Bugun telefonsiz 10 daqiqa faqat bolangizni tinglang va gapini boʻlmang.",
        },
        "ru": {
            "title": "10 минут слушать каждый день",
            "intro": "Ребёнку больше всего нужно ваше полное внимание. Даже 10 минут в день многое меняют.",
            "points": [
                "Отложите телефон и слушайте, глядя ребёнку в глаза.",
                "Не перебивайте и не спешите с советами.",
                "Вместо «Как дела?» спросите «Что смешного было сегодня?»",
                "Делайте это каждый день в одно время, например перед сном.",
            ],
            "try": "Сегодня 10 минут без телефона просто слушайте ребёнка и не перебивайте.",
        },
        "en": {
            "title": "Ten minutes of listening a day",
            "intro": "What your child needs most is your full attention. Even 10 minutes a day changes a lot.",
            "points": [
                "Put the phone aside and listen while looking at your child.",
                "Don't interrupt, and don't rush to give advice.",
                "Instead of \"How was your day?\", ask \"What was funny today?\"",
                "Do it at the same time every day, for example before bed.",
            ],
            "try": "Today, spend 10 minutes without a phone just listening to your child, without interrupting.",
        },
    },
    {
        "key": "sibling_fights",
        "minutes": 4,
        "ages": "3-14",
        "free": False,
        "uz": {
            "title": "Aka-uka va opa-singil janjallari",
            "intro": "Bolalar orasidagi janjal tabiiy. Ota-onaning ishi sudya boʻlish emas, kelishishga oʻrgatish.",
            "points": [
                "Xavfli boʻlmasa, darrov aralashmang, oʻzlari hal qilishga imkon bering.",
                "Aralashsangiz, har birini navbat bilan tinglang.",
                "Aybdorni qidirmang, \"Endi qanday qilamiz?\" deb soʻrang.",
                "Har bir bolaga alohida vaqt ajrating, raqobat kamayadi.",
            ],
            "try": "Keyingi janjalda \"Kim boshladi?\" oʻrniga \"Ikkalangizga ham mos yechim nima?\" deb soʻrang.",
        },
        "ru": {
            "title": "Ссоры братьев и сестёр",
            "intro": "Ссоры между детьми естественны. Задача родителя — не судить, а учить договариваться.",
            "points": [
                "Если не опасно, не вмешивайтесь сразу, дайте детям решить самим.",
                "Если вмешиваетесь, выслушайте каждого по очереди.",
                "Не ищите виноватого, спросите: «Как теперь поступим?»",
                "Уделяйте каждому ребёнку отдельное время, соперничества станет меньше.",
            ],
            "try": "В следующей ссоре вместо «Кто начал?» спросите «Какое решение подойдёт вам обоим?»",
        },
        "en": {
            "title": "When siblings fight",
            "intro": "Fights between siblings are natural. A parent's job is not to judge but to teach them to agree.",
            "points": [
                "If it isn't dangerous, don't step in at once; let them sort it out.",
                "If you do step in, listen to each of them in turn.",
                "Don't look for who is to blame; ask \"What do we do now?\"",
                "Give each child time of their own; the rivalry fades.",
            ],
            "try": "Next time they fight, instead of \"Who started it?\", ask \"What would work for both of you?\"",
        },
    },
]

BY_KEY = {lesson["key"]: lesson for lesson in LESSONS}


def language(value) -> str:
    """The lesson language: uz, ru or en, uz when unknown."""
    value = (value or "").lower()[:2]
    return value if value in LANGUAGES else "uz"
