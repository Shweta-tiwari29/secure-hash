# 🚀 SamarthVaani — Getting Started: 24-Hour Execution Plan

This is your complete, step-by-step guide to building SamarthVaani in 24 hours on CPU-only infrastructure.

---

## Table of Contents

- [Prerequisites](#prerequisites)
- [Team Allocation (2-4 members)](#team-allocation-2-4-members)
- [Phase 1: Data Prep & Platform Setup (Hours 1-4)](#phase-1-data-prep--platform-setup-hours-1-4)
- [Phase 2: Core RAG Engine (Hours 5-12)](#phase-2-core-rag-engine-hours-5-12)
- [Phase 3: Translation & Audio (Hours 13-18)](#phase-3-translation--audio-hours-13-18)
- [Phase 4: UI & Demo Prep (Hours 19-24)](#phase-4-ui--demo-prep-hours-19-24)
- [Critical Path & Dependencies](#critical-path--dependencies)
- [Troubleshooting Common Issues](#troubleshooting-common-issues)

---

## Prerequisites

### Software Requirements

| Tool | Version | Purpose |
|------|---------|---------|
| Python | 3.9+ | Core runtime |
| Databricks Runtime | 14.0+ | Platform |
| pip packages | See requirements.txt | Dependencies |

### Required Python Packages

```txt
# Core RAG
sentence-transformers==2.2.2
faiss-cpu==1.7.4
llama-cpp-python==0.2.0

# Data Processing
pyspark>=3.5.0
pdfplumber==0.10.2
pandas>=2.0.0

# Translation & Audio
indictrans2  # from Bharat-Bricks
gtts==2.3.2
openai-whisper==20231117  # or use Sarvam ASR

# UI
gradio==4.0.0

# Experiment Tracking
mlflow>=2.8.0

# Utilities
numpy>=1.24.0
pickle5>=0.0.12
tqdm>=4.65.0
```

### Bharat-Bricks Starter Kit Notebooks

You MUST have access to these notebooks from the starter kit:

1. **Data Ingestion - Example 2** → For loading data into Delta Lake
2. **Vector Search Setup** → For FAISS indexing on DBFS
3. **RAG Pipeline Notebook** → For the core retrieval-generation pipeline
4. **Multilingual / Translation Wrapper** → For IndicTrans2 integration

### Model Downloads (Do this FIRST — downloads take time)

| Model | Size | Download Command |
|-------|------|-----------------|
| Param-1 (GGUF Q4_K_M) | ~2.5 GB | From Bharat-Bricks starter kit |
| MiniLM-L6-v2 | ~90 MB | `python -c "from sentence_transformers import SentenceTransformer; SentenceTransformer('all-MiniLM-L6-v2')"` |
| IndicTrans2 | ~1.5 GB | From Bharat-Bricks starter kit |
| Whisper (tiny) | ~75 MB | `python -c "import whisper; whisper.load_model('tiny')"` |

---

## Team Allocation (2-4 members)

### 2-Person Team

| Person | Responsibilities |
|--------|-----------------|
| **Person A** (Data + Backend) | Data ingestion, chunking, embedding, FAISS index, RAG pipeline, Param-1 integration |
| **Person B** (Frontend + Integration) | Gradio UI, translation, TTS, demo prep, video recording, write-up |

### 4-Person Team

| Person | Responsibilities |
|--------|-----------------|
| **Person A** (Data Engineer) | Data collection, PDF extraction, cleaning, chunking, Delta Lake setup |
| **Person B** (ML Engineer) | Embeddings, FAISS indexing, RAG pipeline, Param-1 prompt engineering |
| **Person C** (Integration) | IndicTrans2 translation, gTTS audio, Whisper ASR, eligibility engine |
| **Person D** (UI + Demo) | Gradio app, accessibility features, demo script, video recording, write-up |

---

## Phase 1: Data Prep & Platform Setup (Hours 1-4)

### Hour 1: Environment Setup

**Step 1.1**: Create Databricks cluster
```
Cluster Config:
- Runtime: 14.0 LTS (ML)
- Node type: i3.xlarge (or similar CPU instance)
- Workers: 0 (single-node, driver-only)
- Auto-termination: 120 minutes
```

**Step 1.2**: Install packages on cluster
```python
%pip install sentence-transformers faiss-cpu llama-cpp-python pdfplumber gradio gtts mlflow
```

**Step 1.3**: Download models to DBFS
```python
# Download embedding model
from sentence_transformers import SentenceTransformer
model = SentenceTransformer('all-MiniLM-L6-v2')
model.save('/dbfs/models/minilm-l6-v2/')

# Param-1 and IndicTrans2: Load from Bharat-Bricks starter kit
```

### Hours 2-3: Data Collection & Ingestion

**Step 2.1**: Prepare raw data files

Create the following structure on DBFS:
```
dbfs:/data/samarthvaani/
├── raw/
│   ├── rpwd_act_2016.txt          # Full text of the Act
│   ├── schemes/
│   │   ├── adip_scheme.json        # ADIP scheme details
│   │   ├── pension_schemes.json    # All pension schemes
│   │   ├── scholarship_schemes.json
│   │   └── employment_schemes.json
│   ├── circulars/
│   │   ├── circular_001.txt
│   │   └── ...
│   └── facilities/
│       └── ddrc_database.csv
├── processed/
│   └── (will be generated)
└── models/
    ├── minilm-l6-v2/
    ├── param-1-q4.gguf
    └── faiss_index.bin
```

**Step 2.2**: Load RPWD Act into Delta Lake

```python
# Use the Bharat-Bricks Data Ingestion notebook as your template

# Read the RPWD Act text file
with open("/dbfs/data/samarthvaani/raw/rpwd_act_2016.txt", "r") as f:
    rpwd_text = f.read()

# Parse sections (adapt regex to your text format)
import re
sections = re.split(r'(?=\d+\.\s)', rpwd_text)

# Create DataFrame
records = []
for section in sections:
    match = re.match(r'(\d+)\.\s*(.*?)(?:\n|$)', section)
    if match:
        records.append({
            "doc_id": f"rpwd-2016-sec-{match.group(1)}",
            "source": "RPWD Act 2016",
            "section": match.group(1),
            "title": match.group(2).strip(),
            "raw_text": section.strip(),
            "document_type": "act",
        })

df = spark.createDataFrame(records)
df.write.format("delta").mode("overwrite").saveAsTable("samarthvaani.legal_documents")
```

**Step 2.3**: Load scheme metadata

```python
import json

# Read scheme JSONs
schemes = []
for file in dbutils.fs.ls("dbfs:/data/samarthvaani/raw/schemes/"):
    with open(file.path.replace("dbfs:", "/dbfs"), "r") as f:
        schemes.extend(json.load(f))

schemes_df = spark.createDataFrame(schemes)
schemes_df.write.format("delta").mode("overwrite").saveAsTable("samarthvaani.schemes_metadata")
```

**Step 2.4**: Load facility database

```python
facilities_df = spark.read.csv(
    "dbfs:/data/samarthvaani/raw/facilities/ddrc_database.csv",
    header=True, inferSchema=True
)
facilities_df.write.format("delta").mode("overwrite").saveAsTable("samarthvaani.facilities")
```

### Hour 4: Chunking & Embedding

**Step 4.1**: Chunk all documents

```python
from pyspark.sql.functions import udf, col, explode, lit
from pyspark.sql.types import ArrayType, StructType, StructField, StringType, IntegerType

def chunk_text(text, chunk_size=400, overlap=50):
    if not text:
        return []
    words = text.split()
    chunks = []
    start = 0
    while start < len(words):
        end = min(start + chunk_size, len(words))
        chunk = ' '.join(words[start:end])
        if len(chunk.split()) >= 100:
            chunks.append({"chunk_text": chunk, "chunk_index": len(chunks)})
        start += chunk_size - overlap
    if not chunks and words:
        chunks.append({"chunk_text": text, "chunk_index": 0})
    return chunks

chunk_schema = ArrayType(StructType([
    StructField("chunk_text", StringType()),
    StructField("chunk_index", IntegerType()),
]))
chunk_udf = udf(chunk_text, chunk_schema)

# Process all documents
chunks_df = (
    spark.table("samarthvaani.legal_documents")
    .withColumn("chunks", chunk_udf(col("raw_text")))
    .withColumn("chunk", explode("chunks"))
    .select(
        "doc_id", "source", "section", "title", "disability_types",
        col("chunk.chunk_text").alias("chunk_text"),
        col("chunk.chunk_index").alias("chunk_index"),
    )
)

chunks_df.write.format("delta").mode("overwrite").saveAsTable("samarthvaani.document_chunks")
print(f"Total chunks: {chunks_df.count()}")
```

**Step 4.2**: Generate embeddings

```python
from sentence_transformers import SentenceTransformer
import numpy as np

model = SentenceTransformer('/dbfs/models/minilm-l6-v2/')

# Load chunks to pandas for embedding
chunks_pd = spark.table("samarthvaani.document_chunks").toPandas()
texts = chunks_pd['chunk_text'].tolist()

# Batch encode
embeddings = model.encode(texts, batch_size=64, show_progress_bar=True, normalize_embeddings=True)
chunks_pd['embedding'] = embeddings.tolist()

# Save back to Delta Lake
spark.createDataFrame(chunks_pd).write.format("delta").mode("overwrite") \
    .saveAsTable("samarthvaani.document_chunks_embedded")
```

**Step 4.3**: Build FAISS index

```python
import faiss
import pickle

embeddings_array = np.array(chunks_pd['embedding'].tolist(), dtype='float32')

# Build index
index = faiss.IndexFlatIP(384)
index.add(embeddings_array)
print(f"FAISS index: {index.ntotal} vectors")

# Save to DBFS
faiss.write_index(index, "/dbfs/data/samarthvaani/models/faiss_index.bin")

# Save metadata mapping
metadata = chunks_pd[['doc_id', 'source', 'section', 'title', 
                        'disability_types', 'chunk_text', 'chunk_index']].to_dict('records')
with open("/dbfs/data/samarthvaani/models/chunk_metadata.pkl", "wb") as f:
    pickle.dump(metadata, f)
```

**Phase 1 Checkpoint**: You should now have:
- [x] All data in Delta Lake tables
- [x] ~3,000-5,000 chunks with embeddings
- [x] FAISS index saved to DBFS
- [x] Metadata mapping saved

---

## Phase 2: Core RAG Engine (Hours 5-12)

### Hours 5-7: Build the Retrieval + Generation Pipeline

**Step 5.1**: Create the retriever class

```python
# Use the Bharat-Bricks RAG Pipeline Notebook as your starting template

import faiss
import pickle
import numpy as np
from sentence_transformers import SentenceTransformer

class SamarthVaaniRetriever:
    def __init__(self):
        self.embed_model = SentenceTransformer('/dbfs/models/minilm-l6-v2/')
        self.index = faiss.read_index("/dbfs/data/samarthvaani/models/faiss_index.bin")
        with open("/dbfs/data/samarthvaani/models/chunk_metadata.pkl", "rb") as f:
            self.metadata = pickle.load(f)
    
    def retrieve(self, query, top_k=5):
        query_vec = self.embed_model.encode([query], normalize_embeddings=True).astype('float32')
        scores, indices = self.index.search(query_vec, top_k)
        results = []
        for score, idx in zip(scores[0], indices[0]):
            if idx < len(self.metadata):
                chunk = self.metadata[idx].copy()
                chunk['score'] = float(score)
                results.append(chunk)
        return results
```

**Step 5.2**: Initialize Param-1

```python
from llama_cpp import Llama

llm = Llama(
    model_path="/dbfs/data/samarthvaani/models/param-1-q4.gguf",
    n_ctx=2048,
    n_threads=4,
    n_gpu_layers=0,
    verbose=False,
)
```

**Step 5.3**: Build the full pipeline

```python
class SamarthVaaniPipeline:
    def __init__(self):
        self.retriever = SamarthVaaniRetriever()
        self.llm = Llama(
            model_path="/dbfs/data/samarthvaani/models/param-1-q4.gguf",
            n_ctx=2048, n_threads=4, n_gpu_layers=0, verbose=False,
        )
    
    SYSTEM_PROMPT = """You are SamarthVaani, a helpful and empathetic disability rights 
assistant for India. You help Persons with Disabilities understand their legal rights 
under the RPWD Act 2016 and access government welfare schemes.

Rules:
1. Use ONLY the provided context to answer. Do not make up information.
2. Use simple language that an 8th-grade student can understand.
3. Always cite the specific section number or scheme name.
4. Be empathetic, encouraging, and practical.
5. If the context doesn't contain the answer, say so honestly."""

    def query(self, user_question, user_profile=None):
        # Step 1: Retrieve relevant chunks
        chunks = self.retriever.retrieve(user_question, top_k=5)
        
        # Step 2: Assemble context
        context_parts = []
        for i, chunk in enumerate(chunks, 1):
            source = f"[{chunk['source']}"
            if chunk.get('section'):
                source += f", Section {chunk['section']}"
            source += "]"
            context_parts.append(f"Context {i} {source}:\n{chunk['chunk_text']}")
        context = "\n\n---\n\n".join(context_parts)
        
        # Step 3: Build prompt
        profile_str = ""
        if user_profile:
            profile_str = f"\nUser Profile: {user_profile}"
        
        prompt = f"""{self.SYSTEM_PROMPT}

--- RELEVANT LEGAL CONTEXT ---
{context}
--- END CONTEXT ---
{profile_str}

User: {user_question}
SamarthVaani:"""
        
        # Step 4: Generate
        output = self.llm(prompt, max_tokens=512, temperature=0.3, top_p=0.9,
                         repeat_penalty=1.1, stop=["User:", "\n\nUser"])
        
        return {
            "answer": output['choices'][0]['text'].strip(),
            "sources": [(c['source'], c.get('section', '')) for c in chunks],
            "chunks": chunks,
        }
```

### Hours 8-10: Prompt Engineering & Testing

**Step 8.1**: Test with sample queries

```python
pipeline = SamarthVaaniPipeline()

# Test 1: General rights query
result = pipeline.query("What rights do deaf people have for government jobs?")
print(result['answer'])

# Test 2: Scheme eligibility
result = pipeline.query(
    "What assistive devices can I get from the government?",
    user_profile="Locomotor disability, 60%, Maharashtra, Income ₹1.5 lakh"
)
print(result['answer'])

# Test 3: Application help
result = pipeline.query("Help me write an application for ADIP scheme hearing aid")
print(result['answer'])
```

**Step 8.2**: Iterate on the system prompt

Test different prompt variations and log them with MLflow:

```python
import mlflow

mlflow.set_experiment("SamarthVaani-Prompt-Engineering")

prompts_to_test = [
    ("v1_basic", "You are a disability rights assistant..."),
    ("v2_empathetic", "You are SamarthVaani, a caring and knowledgeable..."),
    ("v3_structured", "You are SamarthVaani... Always structure your response as..."),
]

for version, prompt in prompts_to_test:
    with mlflow.start_run(run_name=version):
        mlflow.log_param("prompt_version", version)
        mlflow.log_text(prompt, "system_prompt.txt")
        
        # Run test queries and log quality metrics
        for query in test_queries:
            result = pipeline.query(query)
            mlflow.log_metric(f"response_length_{query[:20]}", len(result['answer']))
```

### Hours 11-12: Add Eligibility Engine & Letter Drafting

**Step 11.1**: Eligibility engine

```python
def check_eligibility(user_profile):
    """Query Delta Lake to find eligible schemes."""
    query = f"""
    SELECT scheme_name, benefit_type, benefit_amount, documents_required
    FROM samarthvaani.schemes_metadata
    WHERE is_active = TRUE
      AND (array_contains(disability_types, '{user_profile["disability_type"]}') 
           OR array_contains(disability_types, 'all'))
      AND min_disability_pct <= {user_profile["disability_pct"]}
      AND (max_income IS NULL OR max_income >= {user_profile["income"]})
      AND (array_contains(eligible_states, '{user_profile["state"]}') 
           OR array_contains(eligible_states, 'all'))
      AND age_min <= {user_profile["age"]}
      AND age_max >= {user_profile["age"]}
    ORDER BY benefit_type
    """
    return spark.sql(query).toPandas()
```

**Phase 2 Checkpoint**: You should now have:
- [x] Working RAG pipeline (retrieve + generate)
- [x] Tested with 5+ sample queries
- [x] Prompt engineering logged in MLflow
- [x] Eligibility engine working
- [x] Letter drafting prompt template

---

## Phase 3: Translation & Audio (Hours 13-18)

### Hours 13-15: IndicTrans2 Integration

```python
# Use the Bharat-Bricks Multilingual/Translation wrapper notebook

# Translation function
def translate_to_language(text, target_lang="hi"):
    """Translate English text to target Indian language."""
    # Using IndicTrans2 from Bharat-Bricks
    # Adapt from the starter kit notebook
    translated = indictrans_translate(text, src="en", tgt=target_lang)
    return translated

# Language mapping
LANGUAGE_MAP = {
    "Hindi": "hi",
    "Marathi": "mr",
    "Tamil": "ta",
    "Telugu": "te",
    "Bengali": "bn",
    "Gujarati": "gu",
    "Kannada": "kn",
    "Malayalam": "ml",
}
```

### Hours 16-18: TTS & ASR Integration

```python
from gtts import gTTS
import tempfile

def text_to_speech(text, lang="hi"):
    """Convert text to speech audio file."""
    tts = gTTS(text=text, lang=lang, slow=False)
    audio_path = tempfile.mktemp(suffix=".mp3")
    tts.save(audio_path)
    return audio_path

# Optional: Whisper ASR for voice input
import whisper

asr_model = whisper.load_model("tiny")

def speech_to_text(audio_path):
    """Convert speech audio to text."""
    result = asr_model.transcribe(audio_path)
    return result["text"]
```

**Phase 3 Checkpoint**:
- [x] Translation working for Hindi + 2 more languages
- [x] TTS generating audio files
- [x] ASR converting voice to text (if time permits)

---

## Phase 4: UI & Demo Prep (Hours 19-24)

### Hours 19-21: Build Gradio UI

```python
import gradio as gr

pipeline = SamarthVaaniPipeline()

def process_query(query_text, audio_input, disability_type, disability_pct,
                  state, income, age, gender, language):
    """Main processing function for Gradio."""
    
    # Handle voice input
    if audio_input:
        query_text = speech_to_text(audio_input)
    
    if not query_text:
        return "Please enter a question or record your voice.", "", "", None
    
    # Build user profile
    user_profile = {
        "disability_type": disability_type,
        "disability_pct": disability_pct,
        "state": state,
        "income": income,
        "age": age,
        "gender": gender,
    }
    
    # Run RAG pipeline
    result = pipeline.query(query_text, user_profile=str(user_profile))
    answer = result['answer']
    sources = "\n".join([f"• {s[0]} - Section {s[1]}" for s in result['sources']])
    
    # Check eligibility
    eligible_schemes = check_eligibility(user_profile)
    schemes_text = eligible_schemes.to_string() if not eligible_schemes.empty else "No additional schemes found."
    
    # Translate if needed
    if language != "English":
        lang_code = LANGUAGE_MAP.get(language, "hi")
        answer = translate_to_language(answer, lang_code)
    
    # Generate audio
    lang_code = LANGUAGE_MAP.get(language, "en")
    audio_path = text_to_speech(answer, lang_code)
    
    return answer, sources, schemes_text, audio_path

# Build the Gradio interface
with gr.Blocks(title="SamarthVaani", theme=gr.themes.Soft()) as app:
    gr.Markdown("# 🏛️ SamarthVaani — AI Disability Rights Navigator")
    gr.Markdown("*Empowering 26 million Indians with AI-powered access to their rights*")
    
    with gr.Row():
        with gr.Column(scale=1):
            gr.Markdown("### 📝 Your Question")
            query_input = gr.Textbox(label="Type your question", lines=3,
                placeholder="e.g., What schemes am I eligible for?")
            audio_input = gr.Audio(label="Or speak your question", type="filepath")
            
            gr.Markdown("### 👤 Your Profile")
            disability_type = gr.Dropdown(
                label="Disability Type",
                choices=["Locomotor", "Visual", "Hearing", "Speech", 
                         "Intellectual", "Autism", "Psychosocial", 
                         "Cerebral Palsy", "Multiple Disabilities"],
            )
            disability_pct = gr.Slider(label="Disability %", minimum=40, maximum=100, step=5, value=60)
            state = gr.Dropdown(label="State", choices=[
                "Maharashtra", "Uttar Pradesh", "Bihar", "Tamil Nadu",
                "West Bengal", "Karnataka", "Rajasthan", "Gujarat",
                "Madhya Pradesh", "Andhra Pradesh", "Other"
            ])
            income = gr.Number(label="Annual Income (₹)", value=150000)
            age = gr.Number(label="Age", value=30)
            gender = gr.Radio(label="Gender", choices=["Male", "Female", "Other"])
            language = gr.Dropdown(
                label="Preferred Language",
                choices=["English", "Hindi", "Marathi", "Tamil", "Telugu", "Bengali"],
                value="English"
            )
            
            submit_btn = gr.Button("🔍 Get My Rights", variant="primary", size="lg")
        
        with gr.Column(scale=1):
            gr.Markdown("### 💡 Answer")
            answer_output = gr.Textbox(label="Explanation", lines=10)
            sources_output = gr.Textbox(label="Legal Sources", lines=3)
            schemes_output = gr.Textbox(label="Eligible Schemes", lines=5)
            audio_output = gr.Audio(label="Listen to Answer", type="filepath")
    
    submit_btn.click(
        fn=process_query,
        inputs=[query_input, audio_input, disability_type, disability_pct,
                state, income, age, gender, language],
        outputs=[answer_output, sources_output, schemes_output, audio_output],
    )

# Launch
app.launch(server_name="0.0.0.0", server_port=7860)
```

### Hours 22-24: Demo Preparation

**Step 22.1**: Test the full flow end-to-end

Run these 3 demo scenarios:
1. **Eligibility Check**: "I have 70% visual impairment in Bihar, what schemes can I get?"
2. **Application Draft**: "Help me apply for ADIP scheme wheelchair"
3. **Grievance**: "My disability pension application was rejected, help me file a complaint"

**Step 22.2**: Record the 2-minute demo video

Script:
```
[0:00-0:15] Problem statement — show the statistics
[0:15-0:45] Architecture slide — explain Delta Lake + RAG + Param-1
[0:45-1:30] Live demo — show Gradio UI, run scenario 1 and 2
[1:30-2:00] Results — "3-week bureaucratic nightmare → 3-second voice interaction"
```

**Step 22.3**: Write the 500-character submission

**Phase 4 Checkpoint**:
- [x] Gradio UI running and accessible
- [x] 3 demo scenarios tested and working
- [x] Demo video recorded (under 2 minutes)
- [x] 500-character write-up finalized
- [x] GitHub repo cleaned up and pushed

---

## Critical Path & Dependencies

```
Hours 1-4: Data Prep (PARALLEL)
  ├── Person A: PDF extraction + Delta Lake ingestion
  └── Person B: Model downloads + environment setup

Hours 5-12: RAG Engine (SEQUENTIAL)
  ├── Retriever (needs FAISS index from Phase 1) ──▶
  ├── Generator (needs Param-1 model) ──▶
  └── Testing & Prompt Engineering

Hours 13-18: Integration (PARALLEL)
  ├── Person A: IndicTrans2 + Eligibility Engine
  └── Person B: gTTS/ASR + Gradio UI scaffolding

Hours 19-24: Polish & Demo (SEQUENTIAL)
  ├── Full integration testing ──▶
  ├── Demo recording ──▶
  └── Submission prep
```

**Critical dependency**: Phase 2 cannot start until Phase 1's FAISS index is ready. Start Phase 1 immediately!

---

## Troubleshooting Common Issues

| Issue | Cause | Solution |
|-------|-------|---------|
| Param-1 running out of memory | Model too large for RAM | Use Q4_K_S instead of Q4_K_M (smaller quantization) |
| FAISS search returning irrelevant results | Embeddings not normalized | Set `normalize_embeddings=True` in SentenceTransformer |
| Param-1 response is garbage | Context window exceeded | Reduce `top_k` from 5 to 3, or reduce `chunk_size` |
| IndicTrans2 failing | Model not loaded correctly | Fall back to `googletrans` library as backup |
| gTTS timeout | Network issue on Databricks | Cache audio files; use `pyttsx3` as offline fallback |
| Gradio not accessible | Firewall on Databricks | Use `server_name="0.0.0.0"` and check security group |
| Slow Param-1 generation | Too few CPU threads | Increase `n_threads` to match cluster CPU cores |
| Delta Lake table not found | Wrong database/path | Run `USE samarthvaani;` or use full table names |
