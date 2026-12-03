# Legado reader module (in-app, not a separate app)

This directory vendors the Legado Android source as an internal Android library in the WebHTV application. It is not an installable application and must not be turned back into a second APK. The only application entry point and `Application` remain in WebHTV `:app`.

The module keeps Legado's native bookshelf, book-source, search, reader, and related screens. Its Room database remains named `legado.db`, separate from WebHTV's database. Embedded startup is handled by the host-side `LegadoReaderRuntime`; do not register Legado's upstream `io.legado.app.App` as the package Application or call its full upstream startup flow without reviewing global side effects.

The vendored upstream snapshot is recorded in [`UPSTREAM.md`](UPSTREAM.md). Legado is licensed under GPL-3.0; see [`LEGADO-LICENSE`](LEGADO-LICENSE). Preserve this notice and the upstream copyright when modifying the module. The private repository does not remove GPL obligations for distributed APKs.

Build and run integration tests before release. In particular, verify manifest merging, resource namespacing, the dedicated Legado preferences file, Room migrations, source-script execution, lifecycle behavior, and WebHTV media playback after the module is added.
