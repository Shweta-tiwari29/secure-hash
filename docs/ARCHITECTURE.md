# 🏗️ SamarthVaani — System Architecture Deep-Dive

This document provides a comprehensive breakdown of the SamarthVaani system architecture, component interactions, and how each piece maps to the Databricks platform.

---

## 1. High-Level Architecture

SamarthVaani follows a **5-layer architecture** designed for CPU-only execution on Databricks:

```
┌───────────────────────────────────────────────────────────────┐
│                    LAYER 1: PRESENTATION                      │
│     Gradio UI  │  Voice I/O  │  Language Selector             │
├───────────────────────────────────────────────────────────────┤
│                    LAYER 2: ORCHESTRATION                     │
│     Query Router  │  Eligibility Engine  │  Session Manager   │
├───────────────────────────────────────────────────────────────┤
│                    LAYER 3: INTELLIGENCE                      │
│     RAG Pipeline  │  Param-1 (Gen)  │  IndicTrans2 (Trans)   │
├───────────────────────────────────────────────────────────────┤
│                    LAYER 4: DATA & RETRIEVAL                  │
│     FAISS Index  │  Delta Lake Tables  │  Spark Processing    │
├───────────────────────────────────────────────────────────────┤
│                    LAYER 5: PLATFORM                          │
│     Databricks Workspace  │  DBFS  │  MLflow  │  Cluster     │
└───────────────────────────────────────────────────────────────┘
```

---

## 2. Component Breakdown

### 2.1 Layer 1: Presentation (Gradio UI)

The user-facing interface is built with Gradio and runs on the Databricks cluster driver node.

**Components:**

| Component | Implementation | Purpose |
|-----------|---------------|---------|
| Text Input | `gr.Textbox` | Free-form query entry |
| Voice Input | `gr.Audio(source="microphone")` | Voice recording for ASR |
| Language Selector | `gr.Dropdown` | Select output language (Hindi, Marathi, Tamil, etc.) |
| Profile Form | `gr.Form` with dropdowns/sliders | Disability type, percentage, state, income, age, gender |
| Output: Explanation | `gr.Textbox` | Plain-language scheme explanation |
| Output: Letter | `gr.Textbox` | Generated application/grievance letter |
| Output: Audio | `gr.Audio` | TTS playback of the response |
| Output: Facilities | `gr.Dataframe` | Nearest DDRCs/hospitals |

**Accessibility Features:**
- High-contrast mode toggle
- Font size adjustment (minimum 18px default)
- Screen-reader-compatible ARIA labels
- Keyboard-only navigation support
- Voice-first interaction flow (no mandatory text input)

---

### 2.2 Layer 2: Orchestration

The orchestration layer routes user requests to the appropriate processing pipeline.

```
User Input
    │
    ├── Is it voice? ──▶ ASR (Whisper tiny / Sarvam) ──▶ Text
    │
    ▼
Query Router
    │
    ├── "What schemes am I eligible for?"  ──▶ Eligibility Engine
    │                                            │
    │                                            ▼
    │                                       Delta Lake Metadata Filter
    │                                            │
    │                                            ▼
    │                                       RAG Pipeline (detailed info)
    │
    ├── "Help me apply for [scheme]"       ──▶ RAG Pipeline + Letter Template
    │
    ├── "My application was rejected"      ──▶ RAG Pipeline + Grievance Template
    │
    ├── "File an RTI for [topic]"          ──▶ RAG Pipeline + RTI Template
    │
    ├── "Where is the nearest DDRC?"       ──▶ Facility Finder (Delta Lake + Haversine)
    │
    └── General question                    ──▶ RAG Pipeline (standard)
```

**Query Classification:**
- Uses keyword matching + simple regex patterns (no ML needed)
- Categories: `eligibility`, `application`, `grievance`, `rti`, `facility`, `general`
- Falls back to `general` RAG if no pattern matches

---

### 2.3 Layer 3: Intelligence

#### 3.3.1 RAG Pipeline Core

```
Query Text
    │
    ▼
┌─────────────────────┐
│  Embedding Model     │
│  MiniLM-L6-v2       │
│  (384 dimensions)    │
│  CPU: ~5ms/query     │
└─────────┬───────────┘
          │
          ▼
┌─────────────────────┐
│  FAISS Index         │
│  IndexFlatIP         │
│  (Inner Product)     │
│  ~2ms search         │
└─────────┬───────────┘
          │
          ▼
┌─────────────────────┐     ┌─────────────────────┐
│  Top-K Retrieval     │     │  Metadata Filter     │
│  K=5 chunks          │────▶│  Disability type     │
│  + MMR Reranking     │     │  State, Category     │
└─────────┬───────────┘     └─────────┬───────────┘
          │                           │
          └───────────┬───────────────┘
                      │
                      ▼
          ┌───────────────────────┐
          │  Context Assembly     │
          │  System Prompt +      │
          │  Retrieved Chunks +   │
          │  User Profile +       │
          │  Query                │
          └───────────┬───────────┘
                      │
                      ▼
          ┌───────────────────────┐
          │  Param-1 (2.9B)      │
          │  GGUF Q4_K_M         │
          │  CPU: ~8-15s/response│
          │  via llama-cpp-python │
          └───────────┬───────────┘
                      │
                      ▼
          ┌───────────────────────┐
          │  Post-Processing      │
          │  Translation (Indic)  │
          │  TTS Audio Gen        │
          └───────────────────────┘
```

#### 3.3.2 Prompt Architecture

The prompt is the most critical component in a no-training RAG system. SamarthVaani uses a **layered prompt strategy**:

```
┌─────────────────────────────────────────────────────┐
│ SYSTEM PROMPT (Fixed)                                │
│                                                      │
│ "You are SamarthVaani, a helpful and empathetic     │
│ disability rights assistant for India. You help     │
│ Persons with Disabilities understand their legal    │
│ rights under the RPWD Act 2016 and access          │
│ government welfare schemes.                          │
│                                                      │
│ Rules:                                               │
│ 1. Use ONLY the provided context to answer.         │
│ 2. Use simple language (8th-grade reading level).   │
│ 3. Always cite the specific section/scheme.         │
│ 4. If asked to draft a letter, use formal Indian    │
│    government letter format.                         │
│ 5. If you don't know, say so honestly.              │
│ 6. Be empathetic and encouraging."                  │
├─────────────────────────────────────────────────────┤
│ CONTEXT (Dynamic - from RAG retrieval)              │
│                                                      │
│ "Relevant Legal Text:                                │
│ [Chunk 1: RPWD Act Section 27 - Transport...]      │
│ [Chunk 2: ADIP Scheme Guidelines...]                │
│ [Chunk 3: State Notification - Maharashtra...]"     │
├─────────────────────────────────────────────────────┤
│ USER PROFILE (Dynamic - from form)                  │
│                                                      │
│ "User Details:                                       │
│ - Disability: Hearing Impairment (70%)              │
│ - State: Maharashtra                                 │
│ - Income: Below ₹3,00,000/year                      │
│ - Age: 34, Gender: Female"                          │
├─────────────────────────────────────────────────────┤
│ USER QUERY                                           │
│                                                      │
│ "What transport schemes can I apply for?"           │
└─────────────────────────────────────────────────────┘
```

#### 3.3.3 Generation Templates

For application and grievance drafting, Param-1 receives additional few-shot examples:

**Application Letter Template:**
```
To,
The [Authority],
[Office Address]

Subject: Application for [Scheme Name] under [Act/Policy]

Respected Sir/Madam,

I, [Full Name], a person with [Disability Type] ([Percentage]%), 
bearing UDID No. [UDID], residing at [Address], [District], 
[State] - [PIN Code], respectfully submit this application for 
[Scheme Name] as per [Section/Clause].

[Body: AI-generated justification using retrieved legal text]

I request your kind consideration and early disposal of my 
application.

Yours faithfully,
[Full Name]
Date: [Date]
Encl: 1. Copy of UDID Card
      2. Income Certificate
      3. [Additional documents as per scheme]
```

---

### 2.4 Layer 4: Data & Retrieval

#### Delta Lake Tables Schema

**Table 1: `legal_documents`**
| Column | Type | Description |
|--------|------|-------------|
| `doc_id` | STRING | Unique document identifier |
| `source` | STRING | RPWD Act / NIMH / DEPwD / State |
| `section` | STRING | Section/Chapter number |
| `title` | STRING | Section title |
| `raw_text` | STRING | Original text content |
| `chunk_id` | STRING | Unique chunk identifier |
| `chunk_text` | STRING | Processed text chunk (300-500 words) |
| `chunk_index` | INT | Position within parent document |
| `disability_types` | ARRAY<STRING> | Relevant disability categories |
| `scheme_name` | STRING | Associated scheme (if applicable) |
| `effective_date` | DATE | Date of notification/amendment |
| `embedding` | ARRAY<FLOAT> | 384-dim MiniLM-L6-v2 embedding |

**Table 2: `schemes_metadata`**
| Column | Type | Description |
|--------|------|-------------|
| `scheme_id` | STRING | Unique scheme identifier |
| `scheme_name` | STRING | Official scheme name |
| `ministry` | STRING | Administering ministry/department |
| `disability_types` | ARRAY<STRING> | Eligible disability types |
| `min_disability_pct` | INT | Minimum disability percentage |
| `max_income` | INT | Income ceiling (₹/year) |
| `eligible_states` | ARRAY<STRING> | States where applicable |
| `age_range` | STRUCT<min: INT, max: INT> | Age eligibility |
| `gender` | STRING | Gender restriction (if any) |
| `benefit_type` | STRING | Financial / Equipment / Service |
| `benefit_amount` | STRING | Description of benefit |
| `documents_required` | ARRAY<STRING> | List of required documents |
| `application_deadline` | DATE | Current deadline |
| `application_url` | STRING | Official application portal |

**Table 3: `facilities`**
| Column | Type | Description |
|--------|------|-------------|
| `facility_id` | STRING | Unique facility identifier |
| `name` | STRING | Facility name |
| `type` | STRING | DDRC / ALIMCO / Hospital / CRC |
| `address` | STRING | Full address |
| `district` | STRING | District name |
| `state` | STRING | State |
| `latitude` | DOUBLE | GPS latitude |
| `longitude` | DOUBLE | GPS longitude |
| `phone` | STRING | Contact number |
| `services` | ARRAY<STRING> | Available services |

**Table 4: `user_sessions`** (for analytics)
| Column | Type | Description |
|--------|------|-------------|
| `session_id` | STRING | Unique session ID |
| `timestamp` | TIMESTAMP | Query timestamp |
| `query_type` | STRING | eligibility/application/grievance/rti/facility/general |
| `disability_type` | STRING | User's disability type |
| `state` | STRING | User's state |
| `language` | STRING | Preferred language |
| `schemes_retrieved` | ARRAY<STRING> | Schemes shown to user |
| `feedback_score` | INT | User satisfaction (1-5) |

---

### 2.5 Layer 5: Platform (Databricks)

| Databricks Feature | Usage in SamarthVaani |
|--------------------|-----------------------|
| **Delta Lake** | All four tables above stored as Delta tables on DBFS |
| **Apache Spark** | PySpark for data ingestion, cleaning, chunking, and batch embedding |
| **DBFS** | FAISS index files, model weights (GGUF), and TTS audio cache |
| **MLflow** | Experiment tracking for prompt variants, chunk sizes, retrieval K values |
| **Cluster** | Single-node CPU cluster (i3.xlarge or similar) running Gradio server |
| **Notebooks** | Interactive development and demo notebooks |
| **Jobs** | Scheduled job for new circular detection and deadline alerts |

---

## 3. Data Flow Diagram

```
                    ┌─────────────────────────┐
                    │     DATA SOURCES         │
                    │                          │
                    │  • RPWD Act 2016 (PDF)  │
                    │  • NIMH Scheme PDFs      │
                    │  • MyScheme.gov.in       │
                    │  • DEPwD Circulars       │
                    │  • State Notifications   │
                    │  • DDRC/ALIMCO Database  │
                    └────────────┬────────────┘
                                 │
                                 ▼
                    ┌─────────────────────────┐
                    │   INGESTION (PySpark)    │
                    │                          │
                    │  PDF → Text Extraction   │
                    │  HTML → Scraping         │
                    │  CSV/JSON → Direct Load  │
                    └────────────┬────────────┘
                                 │
                                 ▼
                    ┌─────────────────────────┐
                    │   PROCESSING (PySpark)   │
                    │                          │
                    │  Text Cleaning           │
                    │  Sentence Segmentation   │
                    │  Chunking (300-500 words)│
                    │  Metadata Extraction     │
                    │  Disability Type Tagging │
                    └────────────┬────────────┘
                                 │
                    ┌────────────┼────────────┐
                    │            │             │
                    ▼            ▼             ▼
           ┌──────────┐  ┌──────────┐  ┌──────────┐
           │Delta Lake │  │ Embedding│  │  FAISS   │
           │  Tables   │  │  (CPU)   │──▶│  Index   │
           └──────────┘  └──────────┘  └──────────┘
                    │                          │
                    └────────────┬─────────────┘
                                 │
                                 ▼
                    ┌─────────────────────────┐
                    │    SERVING (Gradio)      │
                    │                          │
                    │  User Query → Embedding  │
                    │  → FAISS Search          │
                    │  → Context Assembly      │
                    │  → Param-1 Generation    │
                    │  → IndicTrans2 Translate  │
                    │  → gTTS Audio            │
                    │  → Response to User      │
                    └─────────────────────────┘
```

---

## 4. CPU Optimization Strategies

Since the entire system runs on CPU, every component is optimized:

| Component | Optimization | Expected Latency |
|-----------|-------------|-------------------|
| **Embedding** | MiniLM-L6-v2 (22M params, ONNX Runtime) | ~5ms per query |
| **FAISS** | IndexFlatIP (brute-force, but dataset is small ~5K chunks) | ~2ms |
| **Param-1** | GGUF Q4_K_M quantization via llama-cpp-python | 8-15s per response |
| **IndicTrans2** | CTranslate2 quantized (INT8) | ~1-2s per sentence |
| **gTTS** | API call (no local compute) | ~1-3s for audio file |
| **Total E2E** | Query to full response | **~15-25 seconds** |

**Memory Budget (8GB RAM target):**
- Param-1 Q4_K_M: ~2.5 GB
- MiniLM-L6-v2: ~90 MB
- FAISS Index (5K chunks × 384 dims): ~8 MB
- IndicTrans2 INT8: ~1.5 GB
- Python + Gradio overhead: ~500 MB
- **Total: ~4.6 GB** (well within 8GB)

---

## 5. MLflow Integration

Every query is logged for experiment tracking and demo purposes:

```python
import mlflow

mlflow.set_experiment("SamarthVaani-RAG")

with mlflow.start_run():
    # Log parameters
    mlflow.log_param("chunk_size", 400)
    mlflow.log_param("top_k", 5)
    mlflow.log_param("model", "param-1-2.9b-q4_k_m")
    mlflow.log_param("prompt_version", "v3")
    
    # Log metrics
    mlflow.log_metric("retrieval_latency_ms", retrieval_time)
    mlflow.log_metric("generation_latency_ms", generation_time)
    mlflow.log_metric("total_latency_ms", total_time)
    mlflow.log_metric("chunks_retrieved", len(chunks))
    
    # Log artifacts
    mlflow.log_text(system_prompt, "prompts/system_prompt.txt")
    mlflow.log_text(user_query, "queries/latest_query.txt")
    mlflow.log_text(generated_response, "responses/latest_response.txt")
```

This demonstrates to judges that you are treating your RAG pipeline as a proper ML experiment with versioning and reproducibility.
