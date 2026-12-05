# Problem Statement 1 – High-Precision Bond Pricing Engine
- **Candidate Name:** Ashwinth B
- **Institution & Roll Identifier:** Anna University – College of Engineering, Guindy (CEG) | 2023103583
- **GitHub Repository:** [https://github.com/AshwinthB/yubi-challenge](https://github.com/AshwinthB/yubi-challenge)
- **Implementation Commit SHA:** `b3459cf1a7d573d3e2a7438ab5cd57a450105d1e`
- **Target Commit SHA (Final Submission):** `ae42946e9dfddbc88feca9bd7f2b819d65186ff4`

## 1. Problem Definition
Develop a deterministic, high-throughput bond pricing engine supporting market data, bond conventions, day-count calculations, coupon schedules, cash flows, risk analytics, and price elasticity of demand. The engine produces reproducible results across dynamic bond inputs and financial conventions.

## 2. Solution Approach with Use Case
The application supports two workflows:

- **Batch:** Processes bond, market, and demand CSV files, validates records, and generates pricing results, elasticity results, and execution summaries.
- **Interactive:** Accepts bond terms, submits pricing requests to both kernels, and displays backend-generated cash flows.

The reference kernel prioritizes numerical precision; the optimized kernel targets computational efficiency. Comparing them provides an additional numerical validation mechanism.

## 3. User Interface Design
The React and TypeScript frontend provides a batch-results dashboard and an Interactive Pricing interface. Users enter bond terms, settlement dates, yields, and supported conventions. It displays both kernel results and backend-generated cash flows; financial calculations remain in Java.

## 4. System Architecture & Technical Approach
Built using Java 21, Spring Boot 3.4.4, Maven, React, TypeScript, and Docker Compose.

- **ReferenceKernel:** BigDecimal with DECIMAL128 precision.
- **OptimizedKernel:** Uses primitive double arithmetic with StrictMath, with an 80-digit BigDecimal fallback when the absolute dirty price is at least 100,000 or the fractional exponent is negative.
- **Day counts:** ACT/360, ACT/365F, ACT/ACT ISDA, ACT/ACT ICMA, 30/360 US, and 30E/360.
- **Pricing and analytics:** Coupon schedules, accrued interest, clean/dirty prices, yield solving, duration, convexity, and DV01.
- **Market analytics:** Quote processing and demand elasticity estimation.

Financial calculations are separated from Spring Boot. Docker Compose coordinates batch processing, API health, and frontend startup.

## 5. Invariants, Concurrency & Edge Conditions
Tests verify dirty price = clean price + accrued interest, numerical kernel parity, schedule consistency, deterministic parallel execution, and bounded task submission. Edge cases include date boundaries, invalid currencies and frequencies, settlement validation, risk calculations, and unsupported inputs.

## 6. Empirical Benchmarks & Performance Metrics
Latest automated results: 159 Maven tests passed with no failures, errors, or skips; 25 frontend tests passed across four files.

**Post-correction heavy validation:** A 100,000-case run used seed `20261205` and a 70-digit Decimal oracle. Both kernels priced all 96,000 valid cases; all 4,000 intentionally invalid or unsupported cases were rejected. Maximum absolute error was `5.0e-11` for ReferenceKernel and `5.842717291e-10` for OptimizedKernel; maximum kernel difference was approximately `6e-10`. All valid-case comparisons in this dataset were within `1e-8`.

**Historical pre-correction baseline:** On that same heavy dataset, both kernels priced 95,936 of 96,000 valid cases and rejected 64 valid cases. OptimizedKernel's accuracy, counting valid-input failures, was 98.0271% of fields; its maximum absolute error was `625.1427410464`. These results predate the corrections and are superseded by the post-correction results above.

**Historical separate independent validation:** A 517-row comparison (500 random valid bonds, 12 golden cases, and 5 invalid records) found 1,536/1,536 ReferenceKernel fields within `1e-8`. OptimizedKernel had 1,512/1,536 fields within tolerance; 24 clean/dirty checks across 12 records exceeded it. Its maximum absolute error was `0.000989865478415`. This was a distinct dataset from the heavy run.

Docker measurements were separate: a 158.6-second no-cache image build and 19.2-second subsequent startup. A clean-host run completing within three minutes has not been verified.

## 7. Trade-Off Analysis & Scalability Limits
BigDecimal prioritizes precision at higher computational cost; the optimized kernel improves efficiency but requires numerical validation. Parallel processing improves throughput but adds memory and coordination overhead. At 10× scale, likely bottlenecks include CSV parsing, cash-flow generation, memory allocation, and serialization. Proposed improvements include streaming, configurable chunks, reduced allocations, and partitioned processing.

## 8. AI Assistance Audit Log
**Tools:** ChatGPT (GPT-6) and GitHub Copilot in VS Code. AI tools assisted with architecture, implementation, debugging, testing, and documentation; generated suggestions were reviewed and validated.

**AI-assisted flaw and correction:** During Copilot-assisted development of Interactive Pricing, previous pricing results and cash flows remained visible after inputs changed. Input changes now clear both kernel results, the cash-flow schedule, and request-level errors. Inputs are disabled while requests are pending to prevent late responses from restoring stale results. Regression tests cover invalidation, resubmission, and pending-request behavior.
