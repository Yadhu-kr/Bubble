# Architecture Document — Manglish

## 1. System Architecture Diagram

```mermaid
graph TD
    subgraph Android OS Environment
        HostApp[Host App e.g. WhatsApp / Instagram]
        SelectionMenu[Floating Text Selection Menu]
        Clipboard[System Clipboard]
    end

    subgraph Manglish Android Application
        subgraph Interaction Layer
            ProcessTextActivity[ProcessTextActivity - ACTION_PROCESS_TEXT]
            MainActivity[MainActivity - Compose UI]
        end

        subgraph Domain Layer
            ConvertTextUseCase[ConvertTextUseCase]
            BidirectionalLanguageDetector[BidirectionalLanguageDetector]
        end

        subgraph Engines Layer
            MultiTierEngine[MultiTierConversionEngine]
            LocalEngine[BidirectionalLocalEngine]
            AIEngine[GeminiConversionProvider - 2.0 Flash]
        end

        subgraph Data Layer
            Preferences[UserPreferencesRepository - DataStore]
        end
    end

    HostApp -->|User Highlights Text| SelectionMenu
    SelectionMenu -->|Triggers ACTION_PROCESS_TEXT| ProcessTextActivity
    ProcessTextActivity --> ConvertTextUseCase
    ConvertTextUseCase --> BidirectionalLanguageDetector
    ConvertTextUseCase --> MultiTierEngine
    MultiTierEngine --> LocalEngine
    MultiTierEngine --> AIEngine
    MultiTierEngine -.->|Circuit Breaker Fallback| LocalEngine
    ProcessTextActivity -->|Replace in-place| HostApp
    ProcessTextActivity -->|If Read-only| Clipboard
```
