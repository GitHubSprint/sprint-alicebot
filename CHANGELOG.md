# Changelog

## [2026-12-07]

### PL — Obsługa załączników multimodalnych w tagu `<llm>`
- Dodano rekord `ChatAttachment` oraz wsparcie załączników w `ChatContext` i `Chat` (`pendingAttachments`, automatyczne czyszczenie danych binarnych `stripBinaryAttachments()` po wykonaniu tury).
- Rozszerzono `AIMLProcessor.llm(...)` o obsługę załączników sesyjnych: obrazy są przekazywane natywnie do wszystkich providerów, PDF-y natywnie do `GEMINI`, `VERTEX_AI` i `CLAUDE`, a pozostałe dokumenty (oraz PDF-y dla `GPT`, `VLLM`, `OLLAMA`) są konwertowane na tekst przez `AlicebotContextProvider.extractDocumentText(...)`.
- Zaktualizowano `GenAIHelper` o budowanie multimodalnych zapytań JSON dla `GPT`/`VLLM` (`image_url`), `OLLAMA` (`images`), `GEMINI`/`VERTEX_AI` (`inlineData`) i `CLAUDE` (`image` / `document`).

### EN — Multimodal attachment support in `<llm>`
- Added `ChatAttachment` and attachment support in `ChatContext` and `Chat` (`pendingAttachments`, plus `stripBinaryAttachments()` to drop raw binary payloads after each turn).
- Extended `AIMLProcessor.llm(...)` to pass images natively to all providers, PDFs natively to `GEMINI`, `VERTEX_AI`, and `CLAUDE`, and extract text via `AlicebotContextProvider.extractDocumentText(...)` for office/text documents and PDFs on `GPT`, `VLLM`, and `OLLAMA`.
- Updated `GenAIHelper` to build multimodal JSON payloads for `GPT`/`VLLM` (`image_url`), `OLLAMA` (`images`), `GEMINI`/`VERTEX_AI` (`inlineData`), and `CLAUDE` (`image` / `document`).
