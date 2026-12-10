# Skolas ēdienkartes tīmekļa vietnes arhitektūra

Vietnes publiskajā lapā skolēni, vecāki un skolotāji var apskatīt izvēlētās dienas vai nedēļas ēdienkarti. Lietotājs redz ēdiena nosaukumu, kategoriju un norādītos alergēnus. Ja izvēlētajam datumam ēdienkarte nav ievadīta, vietne par to paziņo. Demonstrācijas ierakstiem ir atsevišķa atzīme.

HTML5 nosaka lapu struktūru, CSS3 pielāgo izkārtojumu dažādiem ekrāniem, un JavaScript nosūta HTTP pieprasījumus un attēlo JSON atbildes. Java lietotne ar Spring Boot nodrošina REST API. Maven pārvalda Java bibliotēkas un palaiž automatizētās pārbaudes.

Java piekļūst datubāzei `school_menu.db` ar SQLite JDBC. Kontrolieris saņem pieprasījumus, serviss pārbauda ievadītos datus, un repozitorijs izpilda parametrizētus SQL vaicājumus. Tabulā `menu` glabā ēdienus, bet tabulā `admins` glabā administratoru lietotājvārdus un paroļu BCrypt jaucējvērtības. Spring Security pārbauda administratora sesiju, lomu un CSRF marķieri pieprasījumos, kas maina datus.

Administratora lapā var pievienot, labot un dzēst ēdienus, kā arī importēt CSV failu. Java palaiž Python skriptu `import_menu.py`. Skripts ar bibliotēku `csv` nolasa failu un pārbauda rindas, tad ar `sqlite3` ieraksta tās tajā pašā datubāzē vienā transakcijā. Java saņem importa rezultātu un parāda to administratoram.

Administrators var augšupielādēt, nomainīt vai noņemt ēdiena fotoattēlu. Serveris pārbauda attēla formātu un saglabā JPG vai PNG failu tabulā `menu_photos`. Fotoattēls ir piesaistīts ēdiena identifikatoram un ir redzams ēdiena kartītē publiskajā lapā.

Vietni var demonstrēt lokāli ar divu mācību nedēļu datiem. Automatizētie testi izmanto atsevišķu SQLite datubāzi.
