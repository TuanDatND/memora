---
description: Enforce consistent structure and bilingual (English + Vietnamese) documentation for all docs in the memora project.
---

# Documentation Rules (`memora`)

Whenever creating or updating technical documentation under `docs/`:

1. **Bilingual Requirement (Mandatory):**
   - Every documentation page MUST be written in **two versions** with matching relative paths:
     - English version: `docs/en/<path>.md`
     - Vietnamese version: `docs/vi/<path>.md`
   - Both versions must stay in sync whenever documentation is added or updated.
   - Include a language switcher link at the top of both files pointing to each other:
     - `> **Language:** [English](../en/<path>.md) | [Tiếng Việt](../vi/<path>.md)` (adjust relative depth `../` as needed).

2. **Consistent Structure (Use Template):**
   - Always follow the standard section layout defined in `docs/_template.md`:
     1. Overview & Design Principles
     2. Architecture & Flow (use Mermaid diagrams when describing multi-component flows)
     3. Core Components & Contracts (tables for APIs, Kafka topics/events, DB tables, Redis keys, or key classes)
     4. Examples & Payloads (real JSON / usage snippets)
     5. Error Handling & Edge Cases
     6. Conventions & Evolution Notes
   - Omit a section only if it truly does not apply (never add empty placeholder sections).

3. **Accuracy & Hygiene:**
   - Ground every class name, file path, topic name, endpoint, and schema field in the actual codebase.
   - Never include real secrets or API keys in documentation; reference `.env.example` variable names instead.
