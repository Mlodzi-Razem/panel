# e-KKW — poprawki interfejsu i grafiki latarników

- Układ „Organ i mandaty”: osobna siatka pól i karta parytetu; zwykłe kontrolki nie rozciągają się wraz z kartą.
- Status otwartego naboru ma wysokość i zaokrąglenie przycisków, pozostając nieinteraktywnym statusem.
- Wybór grafiki: stylowany przycisk systemowego selektora, nazwa pliku, podpowiedź i walidacja przed wysłaniem.
- Limit pojedynczej grafiki PNG/JPEG: 10 MB (10 000 000 bajtów). Zmieniono klienta, akcję serwerową, walidację Javy i ograniczenie bazy w nowej migracji 0.0.61.00. Historyczne migracje pozostają bez zmian. Maksymalna długość data URL JPEG wynosi 13 333 359 znaków.
- Next.js: limit żądania Server Action 16 MB. Przed produkcyjnym wdrożeniem sprawdzić również limity pośredniczącego serwera HTTP i zużycie pamięci przy wielu dużych latarnikach. Nadal stosowany jest zapis data URL w PostgreSQL, bez zmiany formatu dotychczasowych grafik.

Test ręczny: zgłoszenie oraz edycja latarnika z plikiem PNG/JPEG powyżej 512 KiB, plik 10 MB, plik ponad limitem, plik niepoprawnego typu i zgłoszenie bez grafiki. Zweryfikować wygląd formularzy na komputerze i telefonie. Nie zmieniono reguł wyborczych ani autoryzacji.
