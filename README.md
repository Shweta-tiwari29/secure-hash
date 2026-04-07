# 🏛️ SamarthVaani — AI-Powered Disability Rights Navigator for India

> *"26 million Indians with disabilities have the right. SamarthVaani gives them the voice."*

[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Platform: Databricks](https://img.shields.io/badge/Platform-Databricks-orange.svg)](https://databricks.com)
[![Models: Bharat-Bricks](https://img.shields.io/badge/Models-Bharat--Bricks-green.svg)](https://github.com/databricks/bharat-bricks)

---

## 📌 Table of Contents

- [Problem Statement](#-problem-statement)
- [Enhanced Problem Scope](#-enhanced-problem-scope)
- [Key Features](#-key-features)
- [Architecture Overview](#-architecture-overview)
- [Tech Stack](#-tech-stack)
- [Quick Start](#-quick-start)
- [Documentation](#-documentation)
- [Submission Checklist](#-submission-checklist)

---

## 🔥 Problem Statement

### The Crisis

India's **26.8 million Persons with Disabilities (PwD)** — as per the 2011 Census — face a bureaucratic labyrinth that systematically denies them access to their legal rights:

| Barrier | Impact |
|---------|--------|
| **Legal Complexity** | The RPWD Act (2016) spans 102 sections across 17 chapters with dense legal jargon |
| **Scheme Fragmentation** | 100+ central and state schemes scattered across 15+ ministries with no unified portal |
| **Application Friction** | Each scheme requires a different formal application letter, often in English |
| **Language Exclusion** | 78% of PwDs live in rural India; only 10% are comfortable with English |
| **Digital Divide** | 60% of PwDs have no access to digital assistance; voice-first interfaces are essential |
| **Awareness Gap** | Only 12% of eligible PwDs are aware of schemes they qualify for (NITI Aayog, 2022) |

### The Human Cost

- A visually impaired farmer in rural Maharashtra doesn't know he qualifies for ₹10,000/year assistive device subsidy.
- A deaf woman in Tamil Nadu cannot draft a formal English letter to apply for the ADIP scheme.
- A family caring for a child with cerebral palsy in Bihar is unaware of the National Trust's respite care benefit.

**SamarthVaani bridges every single one of these gaps.**

---

## 🚀 Enhanced Problem Scope

Beyond the core RAG pipeline, SamarthVaani introduces **six high-impact feature enhancements** that transform it from a chatbot into a comprehensive disability rights platform:

### 1. 🧠 Smart Eligibility Engine
- **What**: Multi-criteria filtering that cross-references disability type, percentage, income, state, age, and gender against all known schemes.
- **Why**: Eliminates the #1 barrier — "I don't know what I qualify for."
- **How**: Rule-based pre-filtering on Delta Lake metadata + RAG for detailed information.

### 2. 📝 Intelligent Application Drafting with Auto-Fill
- **What**: Generates complete, ready-to-submit application letters pre-filled with the user's demographic data.
- **Why**: A formal application letter is the single biggest friction point for PwDs with limited literacy.
- **How**: Param-1 generates the letter using few-shot prompt templates; user data is injected via structured variables.

### 3. 🗣️ Multilingual Voice-First Interface
- **What**: Full voice input (ASR) → AI processing → voice output (TTS) loop in 12+ Indian languages.
- **Why**: 60% of target users have visual or motor impairments that make text-based interfaces unusable.
- **How**: IndicTrans2 for translation + gTTS/Sarvam TTS for audio generation + Whisper/Sarvam ASR for voice input.

### 4. 📊 Grievance & RTI Auto-Drafting
- **What**: If a scheme application is denied or delayed, SamarthVaani auto-drafts a formal grievance letter or RTI (Right to Information) request.
- **Why**: 40% of PwD scheme applications face delays or rejection. Grievance redressal is even more inaccessible than initial applications.
- **How**: Template-based generation with Param-1 using legal precedent chunks from the RAG pipeline.

### 5. 🔔 Proactive Scheme Alerts & Deadline Tracker
- **What**: Notifies users of new schemes, application deadlines, and policy changes relevant to their profile.
- **Why**: Schemes have rolling deadlines that are often missed. New circulars from DEPwD are published without any push notification to beneficiaries.
- **How**: Delta Lake stores a time-series of circulars; a scheduled Spark job detects new entries and matches against user profiles.

### 6. 🏥 Nearest Facility & Contact Finder
- **What**: Returns the nearest district disability rehabilitation centre (DDRC), ALIMCO depot, or government hospital based on the user's location.
- **Why**: Physical access to assessment centres for disability certification is a prerequisite for all schemes.
- **How**: A structured Delta Lake table of facility coordinates + haversine distance calculation.

---

## 🏗️ Architecture Overview

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                          SamarthVaani Architecture                         │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  ┌──────────────┐     ┌──────────────┐     ┌───────────────────────────┐   │
│  │  User Input   │     │  ASR Engine  │     │   Gradio / Notebook UI   │   │
│  │ (Voice/Text)  │────▶│  (Whisper/   │────▶│  Language Dropdown       │   │
│  │               │     │   Sarvam)    │     │  Profile Fields          │   │
│  └──────────────┘     └──────────────┘     └───────────┬───────────────┘   │
│                                                         │                   │
│                                                         ▼                   │
│  ┌──────────────────────────────────────────────────────────────────────┐   │
│  │                    SMART ELIGIBILITY ENGINE                          │   │
│  │  User Profile (Disability Type, %, Income, State, Age, Gender)      │   │
│  │  → Rule-Based Pre-Filter on Delta Lake Metadata                     │   │
│  └──────────────────────────────────┬───────────────────────────────────┘   │
│                                      │                                      │
│                                      ▼                                      │
│  ┌──────────────────────────────────────────────────────────────────────┐   │
│  │                      RAG PIPELINE CORE                              │   │
│  │                                                                      │   │
│  │  ┌─────────────┐   ┌──────────────┐   ┌─────────────────────────┐   │   │
│  │  │  Embedding   │   │  FAISS Index │   │  Context Retrieval      │   │   │
│  │  │  (MiniLM-   │──▶│  (on DBFS)   │──▶│  Top-K Chunks +        │   │   │
│  │  │   L6-v2)    │   │              │   │  Metadata Filtering     │   │   │
│  │  └─────────────┘   └──────────────┘   └──────────┬──────────────┘   │   │
│  │                                                    │                  │   │
│  │                                                    ▼                  │   │
│  │  ┌─────────────────────────────────────────────────────────────┐     │   │
│  │  │                PARAM-1 (2.9B, Quantized, CPU)              │     │   │
│  │  │  System Prompt: SamarthVaani Disability Rights Assistant    │     │   │
│  │  │  + Retrieved Context + User Query + User Profile           │     │   │
│  │  │  → Plain Language Explanation                               │     │   │
│  │  │  → Application Letter Draft                                 │     │   │
│  │  │  → Grievance / RTI Draft (if applicable)                   │     │   │
│  │  └────────────────────────────┬────────────────────────────────┘     │   │
│  └───────────────────────────────┼──────────────────────────────────────┘   │
│                                   │                                         │
│                                   ▼                                         │
│  ┌──────────────────────────────────────────────────────────────────────┐   │
│  │                  POST-PROCESSING LAYER                              │   │
│  │                                                                      │   │
│  │  ┌─────────────┐   ┌──────────────┐   ┌─────────────────────────┐   │   │
│  │  │ IndicTrans2  │   │  gTTS / TTS  │   │  Facility Finder       │   │   │
│  │  │ Translation  │──▶│  Audio Gen   │   │  (Haversine + Delta)   │   │   │
│  │  │ (12+ langs)  │   │  (.mp3)      │   │                         │   │   │
│  │  └─────────────┘   └──────────────┘   └─────────────────────────┘   │   │
│  └──────────────────────────────────────────────────────────────────────┘   │
│                                                                             │
│  ┌──────────────────────────────────────────────────────────────────────┐   │
│  │                    DATABRICKS BACKBONE                              │   │
│  │  Delta Lake Tables │ Apache Spark │ MLflow │ DBFS │ Vector Search  │   │
│  └──────────────────────────────────────────────────────────────────────┘   │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

---

## ⚙️ Tech Stack

| Layer | Technology | Purpose |
|-------|-----------|---------|
| **Data Storage** | Delta Lake (Databricks) | Single source of truth for all legal documents, scheme data, facility locations |
| **Data Processing** | Apache Spark (PySpark) | Text cleaning, chunking, metadata extraction at scale |
| **Embeddings** | `sentence-transformers/all-MiniLM-L6-v2` | CPU-friendly, 384-dim embeddings for semantic search |
| **Vector Search** | FAISS on DBFS | Sub-second similarity search over document chunks |
| **Generation** | Param-1 (2.9B, GGUF Quantized) | CPU-optimized Indian LLM for text generation |
| **Translation** | IndicTrans2 | 22 Indian language translation |
| **Text-to-Speech** | gTTS / Sarvam TTS | Audio output generation |
| **Speech-to-Text** | Whisper (tiny) / Sarvam ASR | Voice input processing |
| **Experiment Tracking** | MLflow | Log prompts, chunk sizes, retrieval metrics |
| **UI** | Gradio | Accessible web interface with voice support |
| **Deployment** | Databricks Cluster Driver Node | Single-URL deployment |

---

## 🚀 Quick Start

```bash
# 1. Clone the repository
git clone https://github.com/Shweta-tiwari29/secure-hash.git
cd secure-hash

# 2. Install dependencies
pip install -r requirements.txt

# 3. Prepare the dataset
python scripts/prepare_data.py --input data/raw/ --output data/processed/

# 4. Build the FAISS index
python scripts/build_index.py --chunks data/processed/chunks.json --output models/faiss_index/

# 5. Launch the Gradio app
python app.py
```

> **On Databricks**: Import the notebooks from `notebooks/` into your workspace and run them in sequence. See [Getting Started Guide](docs/GETTING_STARTED.md) for detailed instructions.

---

## 📚 Documentation

| Document | Description |
|----------|-------------|
| [Architecture Deep-Dive](docs/ARCHITECTURE.md) | Detailed system design and Databricks component mapping |
| [Pipeline Explanation](docs/PIPELINE.md) | End-to-end RAG pipeline with data flow diagrams |
| [Dataset Guide](docs/DATASET_GUIDE.md) | Data sources, preparation, schema, and chunking strategy |
| [Features & Impact](docs/FEATURES.md) | Enhanced feature specifications with impact metrics |
| [Getting Started](docs/GETTING_STARTED.md) | 24-hour execution plan with team allocation |
| [Presentation Guide](docs/PRESENTATION_GUIDE.md) | Pitch script, demo flow, and video recording tips |

---

## ✅ Submission Checklist

- [x] Delta Lake used to store RPWD Act, schemes, and facility data
- [x] Indian models used (Param-1 for generation, IndicTrans2 for translation)
- [x] Architecture Diagram included in README and docs/
- [x] Exact instructions provided to run the RAG pipeline
- [x] Enhanced features documented (Eligibility Engine, Grievance Drafting, Facility Finder)
- [ ] Demo video recorded (under 2 minutes)
- [ ] 500-character write-up completed

---

## 📝 500-Character Write-Up (Template)

> SamarthVaani is an AI-powered disability rights navigator that makes India's RPWD Act (2016) and 100+ PwD welfare schemes accessible to all 26M+ disabled citizens. Built on Databricks with Delta Lake, it uses a CPU-optimized RAG pipeline (FAISS + Param-1 quantized) to retrieve exact legal clauses and generate plain-language explanations, pre-filled application letters, and grievance drafts in 12+ Indian languages with voice I/O. No training needed — pure retrieval-augmented intelligence.

---

## 📄 License

This project is licensed under the MIT License — see [LICENSE](LICENSE) for details.

---

*Built with ❤️ for India's 26 million Persons with Disabilities*
