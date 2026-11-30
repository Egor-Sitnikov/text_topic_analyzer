# Ядро: TDD и фактические проверки

> Исторический протокол первой версии. Описанная ниже однопроходная эвристика
> окончаний заменена русским Snowball; актуальный протокол — `morphology-tdd.md`.

## Источник требований

Контракт делегированного задания: шесть тематик, нормализованное точное сопоставление слов/фраз, уникальное покрытие позиций, статистика окон, ограниченный UTF-8 TSV и опциональные основы.

## RED до реализации

Сначала созданы `TextAnalyzerTest`, `DictionaryLoaderTest` (JUnit 5) и dependency-free `CoreContractProbe`. В тот момент классов ядра не существовало. Доступен JDK `C:\Users\Egor\.jdks\corretto-16.0.2`.

Реально выполнено из корня проекта:

```powershell
& 'C:\Users\Egor\.jdks\corretto-16.0.2\bin\javac.exe' -encoding UTF-8 'src\test\java\ru\coursework\analyzer\core\CoreContractProbe.java'
```

Результат: exit code 1, **3 errors**, `cannot find symbol`: `TextAnalyzer`, `DictionaryEntry`, `Topic`. Это compile-time RED отсутствующего API, не результат запуска JUnit. JUnit-зависимость на этой стадии не использовалась. После этого реализовано ядро. Отдельный тест `fractionalFrequencyAndShortText` добавлен после первого GREEN как дополнительная регрессия; отдельный RED для него не заявляется.

## GREEN

Реально выполнена компиляция всех файлов core/main и core/test JDK16 с JUnit standalone, предоставленным родителем:

```powershell
& 'C:\Users\Egor\.jdks\corretto-16.0.2\bin\javac.exe' -encoding UTF-8 -cp '.tools/test-bootstrap/junit.jar' -d '.tools/test-bootstrap/core-green' (Get-ChildItem 'src/main/java/ru/coursework/analyzer/core/*.java').FullName (Get-ChildItem 'src/test/java/ru/coursework/analyzer/core/*.java').FullName
& 'C:\Users\Egor\.jdks\corretto-16.0.2\bin\java.exe' -jar '.tools/test-bootstrap/junit.jar' execute --class-path '.tools/test-bootstrap/core-green;src/main/resources' --select-package ru.coursework.analyzer.core --disable-banner --details summary
```

Первый прогон: **13/13 successful**. После дополнительной регрессии три последовательных запуска: **14/14 successful**, 0 skipped, 0 failed каждый; 639 / 676 / 634 ms. Первый из этих трёх прошёл: наблюдаемый pass@1=1; хотя бы один из трёх прошёл: pass@3=1; все три прошли: pass^3=1. Это стабильность фиксированного тестового набора, не статистическая оценка генерации решений агентом.

## Гарантии набора

| Поведение | Тесты | Вид |
|---|---|---|
| Пустота, знаки, цифры, emoji; нулевые частоты | empty | unit |
| Unicode NFC/NFKC, ROOT lowercase, ё/е, combining marks, CJK, целые слова | unicodeAndBoundaries | unit |
| Перекрывающиеся фразы, dedup покрытия внутри темы, нулевые записи | overlapAndWindows | unit |
| Дробный знаменатель допустимых окон, фраза длиннее текста | fractionalFrequencyAndShortText | unit |
| Переносы, CRLF, запятая, тире; запрет .!? | sentenceBoundaries | unit |
| Шесть scores, одинаковое целочисленное покрытие, все варианты conclusion | conclusionsAndTies | unit |
| Точный режим по умолчанию, симметричная эвристика основ | optionalStemming | unit |
| Null, неверные выражения, неизменяемые списки | invalidInputsAndImmutableResults | unit |
| 10001 слово и независимые параллельные вызовы | largeAndConcurrent | unit |
| 26 авторских выражений в каждой из 6 тематик | builtIn | resource integration |
| TSV UTF-8/BOM, комментарии, русские темы, merge/dedup | loadAndMerge | file integration |
| Строгие физические номера строк и неизвестная тема | invalidRows | file integration |
| Границы 1 MiB, 10000 строк, 12 слов; превышения | limits | file integration |
| Отсутствующий файл, повреждённый UTF-8 | ioFailures | file integration |

## Семантика и ограничения

- Слово: Unicode-буква, далее буквы/combining marks. Цифры не слова; дефис/апостроф разделяют слова. Запятые и прочие разделители разрешают соседство; только `. ! ?` создают границу предложения (после NFKC также их fullwidth-аналоги). Это не интеллектуальный сегментатор сокращений.
- Выражения: 1–12 слов, `. ! ?` запрещены. DictionaryLoader дедуплицирует **внутри темы** по нормализованным токенам, сохраняя первое написание и порядок. Анализ сохраняет статистику каждой переданной записи, даже если вызывающий код не сделал merge.
- Доля темы: cardinality множества покрытых позиций / все слова. Частота выражения: count / все допустимые окна той же длины. Нулевой знаменатель даёт 0. Победители сравниваются по int coveredWords, перечисляются в порядке Topic.
- Лимит размера **1 MiB = 1048576 байт**, проверяется ограниченным чтением; 10000 непустых некомментированных строк проверяется до дедупликации. Ошибки строки содержат физический номер. Ошибки файла, размера или декодирования не являются ошибками конкретной TSV-строки.
- Stemming — однократное снятие одного из явно заданных русских окончаний с сохранением минимум трёх UTF-16 символов. Это **не лемматизация**, возможны ложные сближения/пропуски, словоизменения с чередованиями не поддерживаются. Одинаковое преобразование применяется ко всем словам и фразам входа/словаря.
- Алгоритм индексирует выражения и перебирает не более 12 длин для каждой позиции; нет перебора всего словаря для каждого слова. Ядро не хранит изменяемое состояние между вызовами.
- API рассчитан на типизированный Java: null отклоняется, dynamic invalid types неприменимы.
- Gradle/full-app/E2E и инструментальное покрытие этим агентом **не запускались**. 80% coverage не заявляется без JaCoCo; требуются проверки родителя в готовом toolchain.
- Попытка делегировать `java-reviewer` реально вернула `Subagent depth limit reached (1)`; независимый финальный code/Java review должен выполнить родитель.
- Git commit не создавался. Другие исходники, build/IO/CLI/GUI не менялись.

## Дополнение: отмена GUI-задач, отдельный RED–GREEN

После запроса родителя сначала добавлен `cooperativeCancellation`: поток прерывается перед анализом; ожидается `CancellationException`, флаг проверяется и очищается строго в `finally` через `Thread.interrupted()`.

Реальный RED: перекомпилированы core/main + core/test прежним javac16, затем JUnit standalone с `--select-method ru.coursework.analyzer.core.TextAnalyzerTest#cooperativeCancellation`. Exit code 1: **1 test failed**, `Expected java.util.concurrent.CancellationException to be thrown, but nothing was thrown`.

Реализованы проверки флага до/после нормализации, на каждой итерации токенизации, индексации словаря, перебора стартовых позиций, регистрации совпадений и формирования статистики. Исключение не перехватывается; флаг не очищается. Одно выполнение встроенного Unicode Normalizer/regex нельзя прервать посередине, проверка выполняется на ближайшей границе операции.

Реальный GREEN уже JDK21: `.tools/jdk-21.0.13.1+2/bin/javac.exe -encoding UTF-8 -cp .tools/test-bootstrap/junit.jar -d .tools/test-bootstrap/core-green21` с теми же наборами исходников. Затем `.tools/jdk-21.0.13.1+2/bin/java.exe -jar .tools/test-bootstrap/junit.jar execute --class-path '.tools/test-bootstrap/core-green21;src/main/resources' --select-package ru.coursework.analyzer.core --disable-banner --details summary` три раза. Все три: **15 tests successful, 0 failed, 0 skipped**, 1002 / 683 / 669 ms. Наблюдаемые pass@1=1, pass@3=1, pass^3=1. Gradle намеренно не запускался одновременно с родителем.
