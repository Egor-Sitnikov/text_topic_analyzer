# IO test fixtures

## `simple.doc`

Unmodified binary test fixture from the **official Apache POI repository**,
not an arbitrary user document.

- Upstream path: `test-data/document/simple.doc`.
- Pinned revision: `5c08e67cd0055d09e267719098ffe73015ced326`.
- Source: https://github.com/apache/poi/blob/5c08e67cd0055d09e267719098ffe73015ced326/test-data/document/simple.doc
- Download: https://raw.githubusercontent.com/apache/poi/5c08e67cd0055d09e267719098ffe73015ced326/test-data/document/simple.doc
- Size: **19,456 bytes**.
- SHA-256: `4876e828e62d490fa188c7c4e47013e2e0dfdf02f5903dfd374bc0d2b2049ca1`.
- License: **Apache License 2.0**, distributed with Apache POI. The upstream
  revision's full `legal/LICENSE` and `legal/NOTICE` are retained alongside the
  fixture as `APACHE-POI-LICENSE.txt` and `APACHE-POI-NOTICE.txt` (unmodified).
  Those files include upstream's broader third-party notices; no bundled POI
  libraries are included here.
- License source: https://github.com/apache/poi/blob/5c08e67cd0055d09e267719098ffe73015ced326/legal/LICENSE
- Notice source: https://github.com/apache/poi/blob/5c08e67cd0055d09e267719098ffe73015ced326/legal/NOTICE

Expected extracted body text, ignoring leading/trailing paragraph whitespace:

```text
This is a simple file created with Word 97-SR2.
```

`DocumentReaderTest.readsOfficialDocFixtureAndEquivalentDocx` asserts this
independent literal, checks that reading leaves the DOC bytes unchanged, and
generates a DOCX with the same paragraph using POI in `@TempDir`. DOC and DOCX
are compared after `String.strip()` because their extractors may use different
trailing paragraph line endings. No network access is needed during tests.
