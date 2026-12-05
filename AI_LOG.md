# AI Assistance Audit Log

## 1. AI tools used

- **ChatGPT (GPT-6):** Architecture discussions, implementation planning, financial-concept clarification, debugging, test strategy, and documentation.
- **GitHub Copilot in VS Code Agent Mode:** Code-generation and implementation assistance, test development, refactoring suggestions, and debugging across the Java backend and React frontend.

AI-generated suggestions were reviewed against project requirements, financial conventions, source behavior, and automated tests. The tools were used as assistants; the resulting implementation and validation remain the developer's responsibility.

## 2. Areas of assistance

AI assistance was used for architecture and separation of financial calculations from Spring Boot; pricing, day-count, coupon-schedule, and risk-analysis implementation; test design; numerical and parallel-processing review; API validation and error handling; the interactive-pricing workflow; and documentation.

## 3. Verified AI-assisted flaw and correction

The initial Interactive Pricing implementation retained previously submitted results when a user edited pricing inputs. That left ReferenceKernel and OptimizedKernel results and the cash-flow schedule visible even though they belonged to an earlier request.

The project conversation history corroborates that the initial interface was implemented during Copilot agent work, the stale-result behavior was then identified during review, and a correction followed. The diagnosis was that input updates changed the form state without invalidating the stored pricing outcomes.

`InteractivePricingPage.updateField` now clears both kernel outcomes, the cash-flow schedule, and the request-level error when a pricing field changes. The regression test `clears submitted results and cash flows when a pricing input changes` verifies that the old values disappear after editing and that a resubmission displays results for the changed yield. The test is in `frontend/src/InteractivePricingPage.test.tsx`.

## 4. Validation

Validation includes Maven unit and integration tests, frontend component and interaction tests, financial invariants, ReferenceKernel/OptimizedKernel comparisons, the separately recorded high-precision Decimal accuracy run, and Docker/API integration checks. The final-audit test counts and the historical heavy-validation metrics are reported separately in `TEST_REPORT.md` and `data/validation/heavy/HEAVY_ACCURACY_REPORT.md`.

## 5. Responsibility

AI tools accelerated implementation and debugging. Requirement interpretation, review of generated changes, financial-convention decisions, and verification remained part of the development process.
