# 🔄 SamarthVaani — RAG Pipeline Detailed Explanation

This document provides an end-to-end walkthrough of the Retrieval-Augmented Generation (RAG) pipeline powering SamarthVaani — from raw data ingestion to the final voice response.

---

## Table of Contents

- [Why RAG (Not Fine-Tuning)?](#why-rag-not-fine-tuning)
- [Pipeline Overview](#pipeline-overview)
- [Stage 1: Data Ingestion](#stage-1-data-ingestion)
- [Stage 2: Text Processing & Chunking](#stage-2-text-processing--chunking)
- [Stage 3: Embedding Generation](#stage-3-embedding-generation)
- [Stage 4: Vector Indexing (FAISS)](#stage-4-vector-indexing-faiss)
- [Stage 5: Query Processing & Retrieval](#stage-5-query-processing--retrieval)
- [Stage 6: Context Assembly & Generation](#stage-6-context-assembly--generation)
- [Stage 7: Translation & Audio Output](#stage-7-translation--audio-output)
- [Stage 8: Letter/Grievance Drafting](#stage-8-lettergrievance-drafting)
- [Performance Benchmarks](#performance-benchmarks)
- [Pipeline Configuration](#pipeline-configuration)

---

## Why RAG (Not Fine-Tuning)?

| Criteria | Fine-Tuning | RAG (Our Approach) |
|----------|-------------|-------------------|
| **Compute Required** | GPU-hours (A100/V100) | CPU-only ✅ |
| **Time Required** | 6-24 hours training | 0 training time ✅ |
| **Data Updates** | Retrain on every new circular | Just add to Delta Lake ✅ |
| **Hallucination Risk** | High (model may confuse sections) | Low (grounded in retrieved text) ✅ |
| **Explainability** | Black-box | Can show source citations ✅ |
| **Hackathon Feasibility** | Impossible in 24 hours on CPU | Fully feasible ✅ |

**The golden rule**: In a hackathon with CPU-only constraints, **never train a model from scratch**. Build a retrieval pipeline that leverages pre-trained models.

---

## Pipeline Overview

```
┌────────────┐   ┌────────────┐   ┌────────────┐   ┌────────────┐
│  OFFLINE    │   │  OFFLINE   │   │  OFFLINE   │   │  OFFLINE   │
│  Stage 1    │──▶│  Stage 2   │──▶│  Stage 3   │──▶│  Stage 4   │
│  Ingest     │   │  Chunk     │   │  Embed     │   │  Index     │
└────────────┘   └────────────┘   └────────────┘   └────────────┘
                                                          │
                                                          │ (pre-built index)
                                                          ▼
┌────────────┐   ┌────────────┐   ┌────────────┐   ┌────────────┐
│  ONLINE     │   │  ONLINE    │   │  ONLINE    │   │  ONLINE    │
│  Stage 5    │──▶│  Stage 6   │──▶│  Stage 7   │──▶│  Stage 8   │
│  Retrieve   │   │  Generate  │   │  Translate │   │  Draft     │
└────────────┘   └────────────┘   └────────────┘   └────────────┘
```

**Offline stages** (run once during setup): Stages 1-4 process documents and build the search index.

**Online stages** (run per user query): Stages 5-8 handle live user interaction.

---

## Stage 1: Data Ingestion

### What Happens
Raw legal and scheme documents are collected from multiple sources and loaded into Delta Lake tables.

### Data Sources

| Source | Format | Content | Records |
|--------|--------|---------|---------|
| **RPWD Act 2016** | PDF | Full text of the Rights of Persons with Disabilities Act | 102 sections |
| **NIMH Scheme Database** | PDF/Web | National Institute for Mental Health scheme details | ~30 schemes |
| **MyScheme.gov.in** | JSON/API | Central government scheme aggregator | ~50 PwD schemes |
| **DEPwD Circulars** | PDF | Department of Empowerment of PwDs notifications | ~100 circulars |
| **State Notifications** | PDF | State-level PwD policies and orders | ~200 notifications |
| **DDRC Database** | CSV | District Disability Rehabilitation Centre locations | ~300 facilities |
| **ALIMCO Depots** | CSV | Artificial Limbs Manufacturing Corporation depot locations | ~25 depots |

### Ingestion Code (PySpark)

```python
from pyspark.sql import SparkSession
from pyspark.sql.types import StructType, StructField, StringType, DateType, ArrayType

spark = SparkSession.builder.appName("SamarthVaani-Ingestion").getOrCreate()

# Define schema
schema = StructType([
    StructField("doc_id", StringType(), False),
    StructField("source", StringType(), False),
    StructField("section", StringType(), True),
    StructField("title", StringType(), True),
    StructField("raw_text", StringType(), False),
    StructField("effective_date", DateType(), True),
    StructField("disability_types", ArrayType(StringType()), True),
])

# Read from CSV/JSON and write to Delta Lake
raw_df = spark.read.json("dbfs:/data/raw/schemes/*.json", schema=schema)
raw_df.write.format("delta").mode("overwrite").saveAsTable("samarthvaani.legal_documents")
```

### Output
- Delta Lake table: `samarthvaani.legal_documents` (~500-800 raw document records)

---

## Stage 2: Text Processing & Chunking

### What Happens
Raw text is cleaned, normalized, and split into overlapping chunks of 300-500 words with metadata preserved.

### Why Chunking Matters

LLMs have context window limits, and FAISS works best on focused text segments. Chunking ensures:
1. **Precise retrieval**: A 400-word chunk about "Section 27 - Transport" is more relevant than a 10,000-word full chapter.
2. **Token budget**: Param-1's context window (~2048 tokens) can fit 3-5 chunks comfortably.
3. **Reduced noise**: Shorter chunks mean less irrelevant text in the generation prompt.

### Chunking Strategy

```
┌─────────────────────────────────────────────┐
│ Full Document (e.g., RPWD Act Chapter V)    │
│                                              │
│  Section 24: Education ..................    │
│  Section 25: Skill Development ..........    │
│  Section 26: Social Security ............    │
│  Section 27: Transportation .............    │
│  Section 28: Accessibility ..............    │
└──────────────────┬──────────────────────────┘
                   │
                   ▼ (Chunking with overlap)
┌─────────┐ ┌─────────┐ ┌─────────┐ ┌─────────┐
│ Chunk 1  │ │ Chunk 2  │ │ Chunk 3  │ │ Chunk 4  │
│ Sec 24   │ │ Sec 24-25│ │ Sec 25-26│ │ Sec 26-27│
│ (400w)   │ │ (400w)   │ │ (400w)   │ │ (400w)   │
│          │ │          │ │          │ │          │
│ overlap  │ │ overlap  │ │ overlap  │ │ overlap  │
│  50w ──────▶  50w ──────▶  50w ──────▶  50w     │
└─────────┘ └─────────┘ └─────────┘ └─────────┘
```

### Chunking Parameters

| Parameter | Value | Rationale |
|-----------|-------|-----------|
| `chunk_size` | 400 words | Balances specificity and context |
| `chunk_overlap` | 50 words | Prevents information loss at boundaries |
| `split_on` | Paragraph boundaries | Preserves semantic coherence |
| `min_chunk_size` | 100 words | Avoids trivially small chunks |

### Processing Code (PySpark)

```python
from pyspark.sql.functions import udf, col, explode, monotonically_increasing_id
from pyspark.sql.types import ArrayType, StructType, StructField, StringType, IntegerType
import re

def clean_text(text):
    """Remove extra whitespace, fix encoding, normalize punctuation."""
    text = re.sub(r'\s+', ' ', text)
    text = re.sub(r'[^\w\s.,;:!?()\-\'\"₹%/]', '', text)
    return text.strip()

def chunk_text(text, chunk_size=400, overlap=50):
    """Split text into overlapping word-based chunks."""
    words = text.split()
    chunks = []
    start = 0
    while start < len(words):
        end = min(start + chunk_size, len(words))
        chunk = ' '.join(words[start:end])
        if len(chunk.split()) >= 100:  # min_chunk_size
            chunks.append({
                'chunk_text': chunk,
                'chunk_index': len(chunks),
                'word_count': len(chunk.split())
            })
        start += chunk_size - overlap
    return chunks

# Register as PySpark UDFs and process
chunk_schema = ArrayType(StructType([
    StructField("chunk_text", StringType()),
    StructField("chunk_index", IntegerType()),
    StructField("word_count", IntegerType()),
]))

chunk_udf = udf(lambda text: chunk_text(clean_text(text)), chunk_schema)

chunks_df = (
    spark.table("samarthvaani.legal_documents")
    .withColumn("chunks", chunk_udf(col("raw_text")))
    .withColumn("chunk", explode(col("chunks")))
    .select(
        col("doc_id"),
        col("source"),
        col("section"),
        col("title"),
        col("disability_types"),
        col("chunk.chunk_text").alias("chunk_text"),
        col("chunk.chunk_index").alias("chunk_index"),
    )
    .withColumn("chunk_id", monotonically_increasing_id())
)

chunks_df.write.format("delta").mode("overwrite").saveAsTable("samarthvaani.document_chunks")
```

### Output
- Delta Lake table: `samarthvaani.document_chunks` (~3,000-5,000 chunks)

---

## Stage 3: Embedding Generation

### What Happens
Each text chunk is converted into a 384-dimensional vector using a lightweight sentence transformer model.

### Model Choice: `sentence-transformers/all-MiniLM-L6-v2`

| Property | Value |
|----------|-------|
| Parameters | 22 million |
| Embedding Dimensions | 384 |
| Max Sequence Length | 256 tokens |
| CPU Inference Speed | ~5ms per sentence |
| Memory Footprint | ~90 MB |
| Quality (MTEB Benchmark) | Rank 50+ (sufficient for domain-specific retrieval) |

**Why this model?**
- Tiny enough for CPU-only execution
- Fast enough for both batch (offline) and single-query (online) embedding
- Quality is sufficient when the retrieval corpus is domain-specific (legal PwD documents)

### Embedding Code

```python
from sentence_transformers import SentenceTransformer
import numpy as np

# Load model (CPU-only, ~90 MB)
embed_model = SentenceTransformer('sentence-transformers/all-MiniLM-L6-v2')

# Batch embed all chunks
chunks_pd = chunks_df.toPandas()
texts = chunks_pd['chunk_text'].tolist()

# Batch encoding (CPU: ~5K chunks in ~25 seconds)
embeddings = embed_model.encode(
    texts,
    batch_size=64,
    show_progress_bar=True,
    normalize_embeddings=True  # For cosine similarity via inner product
)

# Add embeddings back to DataFrame
chunks_pd['embedding'] = embeddings.tolist()

# Write back to Delta Lake
spark.createDataFrame(chunks_pd).write.format("delta").mode("overwrite") \
    .saveAsTable("samarthvaani.document_chunks_embedded")
```

### Output
- Delta Lake table: `samarthvaani.document_chunks_embedded` (each row now has a 384-dim vector)
- Total embedding time: ~25 seconds for 5K chunks on CPU

---

## Stage 4: Vector Indexing (FAISS)

### What Happens
All embeddings are loaded into a FAISS index for sub-millisecond similarity search.

### FAISS Index Type: `IndexFlatIP` (Inner Product)

| Property | Value |
|----------|-------|
| Index Type | Flat (brute-force, exact search) |
| Similarity Metric | Inner Product (equivalent to cosine when normalized) |
| Memory Usage | ~8 MB for 5K × 384 vectors |
| Search Latency | ~2ms for top-5 retrieval |

**Why Flat Index?**
- With only ~5K vectors, approximate search (IVF, HNSW) adds complexity without speed benefit
- Exact search guarantees the best possible retrieval quality
- Memory footprint is negligible

### Indexing Code

```python
import faiss
import numpy as np
import pickle

# Load embeddings from Delta Lake
embeddings_df = spark.table("samarthvaani.document_chunks_embedded").toPandas()
embeddings = np.array(embeddings_df['embedding'].tolist(), dtype='float32')

# Build FAISS index
dimension = 384
index = faiss.IndexFlatIP(dimension)
index.add(embeddings)

print(f"FAISS index built: {index.ntotal} vectors, {dimension} dimensions")

# Save index to DBFS
faiss.write_index(index, "/dbfs/models/samarthvaani/faiss_index.bin")

# Save chunk metadata for retrieval mapping
metadata = embeddings_df[['chunk_id', 'doc_id', 'source', 'section', 'title', 
                            'disability_types', 'chunk_text', 'chunk_index']].to_dict('records')
with open("/dbfs/models/samarthvaani/chunk_metadata.pkl", "wb") as f:
    pickle.dump(metadata, f)
```

### Output
- FAISS index file: `dbfs:/models/samarthvaani/faiss_index.bin` (~8 MB)
- Metadata mapping: `dbfs:/models/samarthvaani/chunk_metadata.pkl`

---

## Stage 5: Query Processing & Retrieval

### What Happens (Online — per user query)
The user's question is embedded and searched against the FAISS index to find the most relevant document chunks.

### Retrieval Flow

```
User: "I am deaf, what transport subsidies are available in Maharashtra?"
                │
                ▼
┌───────────────────────────────────────────┐
│ Step 1: Query Embedding                   │
│                                            │
│ embed_model.encode(query)                 │
│ → 384-dim vector                          │
│ Latency: ~5ms                             │
└──────────────────┬────────────────────────┘
                   │
                   ▼
┌───────────────────────────────────────────┐
│ Step 2: FAISS Search                      │
│                                            │
│ index.search(query_vector, k=10)          │
│ → Top 10 candidate chunks with scores    │
│ Latency: ~2ms                             │
└──────────────────┬────────────────────────┘
                   │
                   ▼
┌───────────────────────────────────────────┐
│ Step 3: Metadata Filtering                │
│                                            │
│ Filter candidates by:                     │
│ - disability_type contains "hearing"      │
│ - state is "Maharashtra" or "central"     │
│ → Reduces to top 5 relevant chunks       │
│ Latency: ~1ms                             │
└──────────────────┬────────────────────────┘
                   │
                   ▼
┌───────────────────────────────────────────┐
│ Step 4: MMR Re-ranking (Optional)         │
│                                            │
│ Maximal Marginal Relevance to ensure      │
│ diversity among retrieved chunks          │
│ → Final top 3-5 chunks                   │
│ Latency: ~1ms                             │
└──────────────────┬────────────────────────┘
                   │
                   ▼
Retrieved Chunks:
  1. RPWD Act Section 27(1): "The appropriate Government shall..."
  2. Maharashtra State Transport Notification 2019: "All PwDs with..."
  3. ADIP Scheme Transport Component: "Persons with hearing..."
```

### Retrieval Code

```python
import faiss
import numpy as np
import pickle

class SamarthVaaniRetriever:
    def __init__(self, index_path, metadata_path, embed_model):
        self.index = faiss.read_index(index_path)
        with open(metadata_path, "rb") as f:
            self.metadata = pickle.load(f)
        self.embed_model = embed_model
    
    def retrieve(self, query, user_profile=None, top_k=5, initial_k=10):
        # Step 1: Embed the query
        query_vector = self.embed_model.encode([query], normalize_embeddings=True)
        
        # Step 2: FAISS search
        scores, indices = self.index.search(query_vector.astype('float32'), initial_k)
        
        # Step 3: Get candidate chunks with metadata
        candidates = []
        for score, idx in zip(scores[0], indices[0]):
            if idx < len(self.metadata):
                chunk = self.metadata[idx].copy()
                chunk['relevance_score'] = float(score)
                candidates.append(chunk)
        
        # Step 4: Metadata filtering (if user profile provided)
        if user_profile:
            filtered = []
            for chunk in candidates:
                disability_match = (
                    not chunk.get('disability_types') or
                    user_profile.get('disability_type', '').lower() in 
                    [d.lower() for d in chunk['disability_types']]
                )
                if disability_match:
                    filtered.append(chunk)
            candidates = filtered if filtered else candidates  # fallback to unfiltered
        
        # Return top-k
        return candidates[:top_k]
```

---

## Stage 6: Context Assembly & Generation

### What Happens
Retrieved chunks are assembled into a structured prompt and fed to Param-1 for response generation.

### Context Assembly

```python
def assemble_context(retrieved_chunks, user_query, user_profile):
    """Build the full prompt for Param-1."""
    
    # System prompt
    system = """You are SamarthVaani, a helpful and empathetic disability rights 
assistant for India. You help Persons with Disabilities understand their legal 
rights under the RPWD Act 2016 and access government welfare schemes.

Rules:
1. Use ONLY the provided context to answer. Do not make up information.
2. Use simple language that an 8th-grade student can understand.
3. Always cite the specific section number or scheme name.
4. Be empathetic, encouraging, and practical.
5. If the context doesn't contain the answer, say so honestly.
6. When listing schemes, include eligibility criteria and benefit amount."""

    # Context from retrieval
    context_parts = []
    for i, chunk in enumerate(retrieved_chunks, 1):
        source_info = f"[Source: {chunk['source']}"
        if chunk.get('section'):
            source_info += f", Section {chunk['section']}"
        source_info += "]"
        context_parts.append(f"Context {i} {source_info}:\n{chunk['chunk_text']}")
    
    context = "\n\n---\n\n".join(context_parts)
    
    # User profile
    profile = ""
    if user_profile:
        profile = f"""
User Profile:
- Disability Type: {user_profile.get('disability_type', 'Not specified')}
- Disability Percentage: {user_profile.get('disability_pct', 'Not specified')}%
- State: {user_profile.get('state', 'Not specified')}
- Annual Income: ₹{user_profile.get('income', 'Not specified')}
- Age: {user_profile.get('age', 'Not specified')}
- Gender: {user_profile.get('gender', 'Not specified')}
"""
    
    # Assemble full prompt
    full_prompt = f"""{system}

--- RELEVANT LEGAL CONTEXT ---
{context}
--- END CONTEXT ---
{profile}
User Question: {user_query}

SamarthVaani:"""
    
    return full_prompt
```

### Generation with Param-1

```python
from llama_cpp import Llama

class SamarthVaaniGenerator:
    def __init__(self, model_path):
        self.llm = Llama(
            model_path=model_path,
            n_ctx=2048,          # Context window
            n_threads=4,          # CPU threads
            n_gpu_layers=0,       # CPU-only
            verbose=False,
        )
    
    def generate(self, prompt, max_tokens=512, temperature=0.3):
        """Generate response using Param-1 (quantized)."""
        output = self.llm(
            prompt,
            max_tokens=max_tokens,
            temperature=temperature,    # Low for factual responses
            top_p=0.9,
            repeat_penalty=1.1,
            stop=["User:", "\n\nUser", "---"],
        )
        return output['choices'][0]['text'].strip()
```

### Expected Generation Time
- **Prompt tokens**: ~800-1200 (system + context + profile + query)
- **Generation tokens**: ~200-500
- **CPU latency**: 8-15 seconds (Param-1 Q4_K_M on 4-core CPU)

---

## Stage 7: Translation & Audio Output

### What Happens
The English response from Param-1 is translated into the user's preferred language and converted to speech.

### Translation with IndicTrans2

```python
# Using the Bharat-Bricks IndicTrans2 wrapper
from indictrans2 import IndicTransToolkit

translator = IndicTransToolkit()

def translate_response(text, target_lang="hi"):
    """Translate English text to target Indian language."""
    # Supported: hi, mr, ta, te, bn, gu, kn, ml, or, pa, as, ur
    translated = translator.translate(
        text,
        src_lang="en",
        tgt_lang=target_lang,
    )
    return translated
```

### Text-to-Speech with gTTS

```python
from gtts import gTTS
import tempfile

def generate_audio(text, lang="hi"):
    """Generate TTS audio from text."""
    tts = gTTS(text=text, lang=lang, slow=False)
    audio_path = tempfile.mktemp(suffix=".mp3")
    tts.save(audio_path)
    return audio_path
```

### Language Support Matrix

| Language | Code | IndicTrans2 | gTTS | Priority |
|----------|------|-------------|------|----------|
| Hindi | hi | ✅ | ✅ | P0 |
| Marathi | mr | ✅ | ✅ | P0 |
| Tamil | ta | ✅ | ✅ | P1 |
| Telugu | te | ✅ | ✅ | P1 |
| Bengali | bn | ✅ | ✅ | P1 |
| Gujarati | gu | ✅ | ✅ | P2 |
| Kannada | kn | ✅ | ✅ | P2 |
| Malayalam | ml | ✅ | ✅ | P2 |
| Odia | or | ✅ | ⚠️ | P2 |
| Punjabi | pa | ✅ | ✅ | P2 |
| Assamese | as | ✅ | ⚠️ | P3 |
| Urdu | ur | ✅ | ✅ | P3 |

---

## Stage 8: Letter/Grievance Drafting

### What Happens
When the user requests a formal document (application, grievance, or RTI), the pipeline adds template instructions to the generation prompt.

### Document Types

| Type | Trigger Phrases | Template |
|------|----------------|----------|
| **Application** | "apply for", "help me get", "I want to apply" | Formal government application letter |
| **Grievance** | "rejected", "delayed", "not received", "complaint" | Grievance redressal letter |
| **RTI** | "RTI", "right to information", "file RTI" | RTI application under RTI Act 2005 |

### Application Generation Flow

```
User: "Help me apply for ADIP scheme wheelchair"
    │
    ├── Query Router: type = "application"
    │
    ├── RAG Retrieval: Gets ADIP scheme chunks
    │
    ├── Template Injection into Prompt:
    │   "Generate a formal application letter in the following format:
    │    To: [Authority from retrieved context]
    │    Subject: Application for [Scheme Name]
    │    Body: [Use retrieved legal clauses as justification]
    │    Fill in the user's profile details."
    │
    ├── Param-1 Generation: Complete letter
    │
    ├── Translation: English → User's language
    │
    └── TTS: Audio version of the letter
```

---

## Performance Benchmarks

### End-to-End Latency Breakdown

| Stage | Latency | Notes |
|-------|---------|-------|
| ASR (if voice input) | 1-3s | Whisper tiny / Sarvam |
| Query Embedding | 5ms | MiniLM-L6-v2 |
| FAISS Search | 2ms | IndexFlatIP, 5K vectors |
| Metadata Filtering | 1ms | In-memory Python |
| Context Assembly | <1ms | String formatting |
| **Param-1 Generation** | **8-15s** | **Bottleneck** |
| Translation | 1-2s | IndicTrans2 INT8 |
| TTS Audio | 1-3s | gTTS API |
| **Total (text input)** | **~10-20s** | |
| **Total (voice input)** | **~11-23s** | |

### Retrieval Quality Metrics (Target)

| Metric | Target | Measurement |
|--------|--------|-------------|
| **Recall@5** | >85% | Relevant chunk in top 5 |
| **Precision@3** | >70% | At least 2 of 3 chunks relevant |
| **MRR** | >0.75 | Relevant chunk ranked first most of the time |
| **Answer Grounding** | 100% | Every claim traceable to a retrieved chunk |

---

## Pipeline Configuration

All tunable parameters in one place:

```python
# config.py
PIPELINE_CONFIG = {
    # Chunking
    "chunk_size": 400,           # words per chunk
    "chunk_overlap": 50,         # overlapping words
    "min_chunk_size": 100,       # minimum chunk size
    
    # Embedding
    "embed_model": "sentence-transformers/all-MiniLM-L6-v2",
    "embed_dim": 384,
    "embed_batch_size": 64,
    
    # Retrieval
    "initial_k": 10,             # candidates before filtering
    "top_k": 5,                  # final chunks to use
    "similarity_threshold": 0.3, # minimum relevance score
    
    # Generation
    "llm_model": "param-1-2.9b-q4_k_m.gguf",
    "max_tokens": 512,
    "temperature": 0.3,
    "top_p": 0.9,
    "context_window": 2048,
    "n_threads": 4,
    
    # Translation
    "default_language": "hi",
    "translation_model": "indictrans2",
    
    # TTS
    "tts_engine": "gtts",
    "tts_slow": False,
}
```

These parameters should be logged with **MLflow** for every experiment run, enabling judges to see systematic tuning.
