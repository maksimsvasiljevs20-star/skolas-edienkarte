-- Демонстрационное меню на десять учебных дней. Понедельник передаёт сервер.
-- При самостоятельном выполнении файла используется понедельник текущей недели.
WITH week_start(monday) AS (
    VALUES (coalesce(?, date('now', 'localtime', '-6 days', 'weekday 1')))
), demo(day_offset, category, dish_name, allergens) AS (
    VALUES
        (0, 'Brokastis', 'Auzu pārslu putra ar ogām', 'Glutēns, piens'),
        (0, 'Zupa', 'Ķirbju krēmzupa ar grauzdiņiem', 'Glutēns, piens'),
        (0, 'Pamatēdiens', 'Vistas fileja ar kartupeļu biezeni', 'Piens'),
        (0, 'Deserts', 'Biezpiena krēms ar ogām', 'Piens'),
        (0, 'Dzēriens', 'Ābolu kompots', ''),
        (1, 'Brokastis', 'Omlete ar tomātiem un rudzu maizi', 'Olas, piens, glutēns'),
        (1, 'Zupa', 'Dārzeņu zupa ar pupiņām', 'Selerijas'),
        (1, 'Pamatēdiens', 'Cūkgaļas sautējums ar griķiem', 'Selerijas'),
        (1, 'Deserts', 'Cepts ābols ar kanēli', ''),
        (1, 'Dzēriens', 'Dzērveņu morss', ''),
        (2, 'Brokastis', 'Prosas putra ar žāvētām aprikozēm', 'Piens'),
        (2, 'Zupa', 'Biešu zupa ar skābo krējumu', 'Piens, selerijas'),
        (2, 'Pamatēdiens', 'Cepta menca ar rīsiem un gurķu salātiem', 'Zivis, piens'),
        (2, 'Deserts', 'Jogurts ar avenēm', 'Piens'),
        (2, 'Dzēriens', 'Piparmētru tēja', ''),
        (3, 'Brokastis', 'Pilngraudu maize ar sieru un gurķi', 'Glutēns, piens'),
        (3, 'Zupa', 'Vistas buljons ar nūdelēm', 'Glutēns, olas, selerijas'),
        (3, 'Pamatēdiens', 'Tītara kotlete ar ceptiem dārzeņiem', 'Olas, glutēns'),
        (3, 'Deserts', 'Bumbieru un ābolu salāti', ''),
        (3, 'Dzēriens', 'Ūdens ar citronu', ''),
        (4, 'Brokastis', 'Rīsu putra ar āboliem', 'Piens'),
        (4, 'Zupa', 'Lēcu zupa ar burkāniem', 'Selerijas'),
        (4, 'Pamatēdiens', 'Pilngraudu makaroni ar tomātu mērci un sieru', 'Glutēns, piens'),
        (4, 'Deserts', 'Burkānu kēkss', 'Glutēns, olas'),
        (4, 'Dzēriens', 'Kumelīšu tēja', ''),
        (7, 'Brokastis', 'Griķu putra ar sviestu', 'Piens'),
        (7, 'Zupa', 'Kartupeļu un puravu krēmzupa', 'Piens'),
        (7, 'Pamatēdiens', 'Vistas un dārzeņu plovs', 'Selerijas'),
        (7, 'Deserts', 'Melleņu ķīselis ar vaniļas mērci', 'Piens, olas'),
        (7, 'Dzēriens', 'Upeņu dzēriens', ''),
        (8, 'Brokastis', 'Biezpiena plācenīši ar ievārījumu', 'Piens, olas, glutēns'),
        (8, 'Zupa', 'Zirņu zupa ar burkāniem', 'Selerijas'),
        (8, 'Pamatēdiens', 'Liellopa gaļas sautējums ar kartupeļiem', 'Selerijas'),
        (8, 'Deserts', 'Banāns', ''),
        (8, 'Dzēriens', 'Mežrozīšu tēja', ''),
        (9, 'Brokastis', 'Auzu pārslu putra ar banānu', 'Glutēns, piens'),
        (9, 'Zupa', 'Ziedkāpostu krēmzupa', 'Piens'),
        (9, 'Pamatēdiens', 'Zivju kotlete ar pērļu grūbām', 'Zivis, glutēns, olas'),
        (9, 'Deserts', 'Rupjmaizes kārtojums', 'Glutēns, piens'),
        (9, 'Dzēriens', 'Ābolu un bumbieru kompots', ''),
        (10, 'Brokastis', 'Vārīta ola ar pilngraudu maizi', 'Olas, glutēns'),
        (10, 'Zupa', 'Tomātu zupa ar rīsiem', 'Selerijas'),
        (10, 'Pamatēdiens', 'Vistas gaļas mērce ar kartupeļiem', 'Piens, glutēns'),
        (10, 'Deserts', 'Jogurts ar āboliem un kanēli', 'Piens'),
        (10, 'Dzēriens', 'Aveņu tēja', ''),
        (11, 'Brokastis', 'Mannas putra ar upeņu ievārījumu', 'Glutēns, piens'),
        (11, 'Zupa', 'Kāpostu zupa ar dārzeņiem', 'Selerijas'),
        (11, 'Pamatēdiens', 'Rīsi ar turku zirņiem un ceptiem dārzeņiem', ''),
        (11, 'Deserts', 'Biezpiens ar ābolu biezeni', 'Piens'),
        (11, 'Dzēriens', 'Ūdens ar ābolu šķēlītēm', '')
)
INSERT INTO menu (date, category, dish_name, allergens, is_demo)
SELECT date(monday, printf('+%d days', day_offset)), category, dish_name, allergens, 1
FROM demo CROSS JOIN week_start
WHERE true
ON CONFLICT (date, category, dish_name) DO NOTHING;
