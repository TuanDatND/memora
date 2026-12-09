---
description: Require bilingual (English + Vietnamese) technical documentation whenever a feature is completed, and enforce consistent structure for all docs in the memora project.
---

# Documentation Rules (`memora`)

1. **Feature Completion Requirement (Mandatory):**
   - Whenever a feature, service, endpoint, Kafka flow, or significant refactoring is completed, you **MUST** create or update its technical documentation under `docs/` before considering the task done.
   - If the feature modifies an existing documented component (API contract, DB schema, Kafka topic, architecture, or class structure), update the corresponding existing doc in the same task/PR instead of letting docs go stale.

2. **Bilingual Requirement (Mandatory):**
   - Every documentation page MUST be written in **two versions** with matching relative paths:
     - English version: `docs/en/<path>.md`
     - Vietnamese version: `docs/vi/<path>.md`
   - Both versions must stay in sync whenever documentation is added or updated.
   - Include a language switcher link at the top of both files pointing to each other:
     - `> **Language:** [English](../en/<path>.md) | [Tiếng Việt](../vi/<path>.md)` (adjust relative depth `../` as needed).

3. **Consistent Structure (Use Template):**
   - Always follow the standard section layout defined in `docs/_template.md`:
     1. Overview & Design Principles
     2. Architecture & Flow (use Mermaid diagrams when describing multi-component flows)
     3. Core Components & Contracts (tables for APIs, Kafka topics/events, DB tables, Redis keys, or key classes)
     4. Examples & Payloads (real JSON / usage snippets)
     5. Error Handling & Edge Cases
     6. Conventions & Evolution Notes
   - Omit a section only if it truly does not apply (never add empty placeholder sections).

4. **Accuracy & Hygiene:**
   - Ground every class name, file path, topic name, endpoint, and schema field in the actual codebase.
   - Never include real secrets or API keys in documentation; reference `.env.example` variable names instead.
