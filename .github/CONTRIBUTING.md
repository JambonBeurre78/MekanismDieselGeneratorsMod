# Contributing to Mekanism Diesel Generators

Pull requests are welcome, whether it is a bug fix, a translation, a new texture or a feature. For anything big, open an
issue first so we can agree on the direction before you spend time on it.

## Ground rules

- One topic per pull request. Small, focused changes are reviewed much faster.
- Code, comments, commit messages and PR descriptions are in English.
- Code style: Java 21, 4-space indentation, no tabs, no wildcard imports, no trailing whitespace; follow the surrounding
  code. See `.editorconfig`.
- Ponder scenes are English only.
- Generated resources under `src/generated` and `src/main/resources` (blockstates, item models, `sounds.json`, machine
  data, models, textures) are produced by the author's asset pipeline, which is not part of this repository. Please edit
  Java code, lang files and data JSON / recipes. Large model or texture changes can be discussed in an issue first.

## Building and testing

```bash
./gradlew build                  # compile + jar (Java 21)
./gradlew runData                # after any recipe change
./gradlew runGameTestServer      # in-game tests, all must pass
./gradlew test                   # unit tests, if present
```

## Translations

Language files live in `src/main/resources/assets/mekanismdieselgenerators/lang/`. Send a pull request that adds or
updates `<code>.json`, keeping the same keys as `en_us.json`.

## Forks

Forks are welcome. Keep `LICENSE` and `THIRD_PARTY_NOTICES.md`, and credit
"Based on Mekanism Diesel Generators by JambonBeurre78".
