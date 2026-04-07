# 📊 SamarthVaani — Dataset Guide

This document details all data sources, how to acquire them, the preprocessing pipeline, schema definitions, and the chunking strategy for the SamarthVaani RAG system.

---

## Table of Contents

- [Dataset Overview](#dataset-overview)
- [Data Source 1: RPWD Act 2016](#data-source-1-rpwd-act-2016)
- [Data Source 2: Government PwD Schemes](#data-source-2-government-pwd-schemes)
- [Data Source 3: DEPwD Circulars & Notifications](#data-source-3-depwd-circulars--notifications)
- [Data Source 4: State-Level Policies](#data-source-4-state-level-policies)
- [Data Source 5: DDRC & Facility Database](#data-source-5-ddrc--facility-database)
- [Data Source 6: Scheme Application Templates](#data-source-6-scheme-application-templates)
- [Data Preparation Pipeline](#data-preparation-pipeline)
- [Schema Definitions](#schema-definitions)
- [Chunking Strategy Deep-Dive](#chunking-strategy-deep-dive)
- [Data Quality Checklist](#data-quality-checklist)

---

## Dataset Overview

| Source | Records | Format | Size | Priority |
|--------|---------|--------|------|----------|
| RPWD Act 2016 | 102 sections, 17 chapters | PDF → Text | ~200 KB | P0 (Critical) |
| Central PwD Schemes | ~50 schemes | JSON/CSV | ~500 KB | P0 (Critical) |
| DEPwD Circulars | ~100 notifications | PDF → Text | ~2 MB | P1 (Important) |
| State Policies | ~200 notifications | PDF → Text | ~5 MB | P1 (Important) |
| DDRC/Facility DB | ~325 facilities | CSV | ~50 KB | P1 (Important) |
| Application Templates | ~20 templates | Text | ~30 KB | P2 (Nice-to-have) |
| **Total** | **~800 documents** | **Mixed** | **~8 MB text** | |
| **After Chunking** | **~3,000-5,000 chunks** | **Delta Lake** | **~15 MB with embeddings** | |

---

## Data Source 1: RPWD Act 2016

### Description
The Rights of Persons with Disabilities Act, 2016, is the primary legislation governing disability rights in India. It replaced the 1995 Act and expanded the definition from 7 to 21 disability types.

### Acquisition
- **Official Source**: [Legislative Department, Ministry of Law](https://legislative.gov.in/actsofparliamentfromtheyear/rights-persons-disabilities-act-2016)
- **Direct PDF**: Available from [India Code](https://www.indiacode.nic.in/)
- **Alternative**: Pre-extracted text from [MyGov](https://www.mygov.in/) or legal databases

### Key Sections for RAG

| Chapter | Sections | Topic | Chunks (est.) |
|---------|----------|-------|---------------|
| I | 1-2 | Definitions (21 disability types) | 5-8 |
| II | 3-5 | Rights & Entitlements | 8-12 |
| III | 6-15 | Education | 15-20 |
| IV | 16-23 | Skill Development & Employment | 12-18 |
| V | 24-30 | Social Security, Health, Transport | 15-20 |
| VI | 31-39 | Special Provisions (Benchmark Disabilities) | 10-15 |
| VII | 40-46 | Certification & Registration | 8-12 |
| VIII | 47-55 | Central/State Advisory Boards | 8-10 |
| IX | 56-73 | Chief Commissioner & Grievance Redressal | 15-20 |
| X-XVII | 74-102 | Offences, Penalties, Rules | 10-15 |

### Preprocessing Steps
1. Extract text from PDF using `PyPDF2` or `pdfplumber`
2. Parse section boundaries using regex: `r'(\d+)\.\s*\(1\)'` for section starts
3. Remove page headers/footers and footnote markers
4. Normalize Hindi/legal terms (e.g., "Govt." → "Government")
5. Tag each section with relevant disability types using keyword matching

### Sample Record

```json
{
    "doc_id": "rpwd-2016-sec-27",
    "source": "RPWD Act 2016",
    "section": "27",
    "title": "Transportation",
    "raw_text": "The appropriate Government shall take suitable measures to provide— (a) facilities for persons with disabilities at bus stops, railway stations and airports conforming to the accessibility standards relating to parking spaces, toilets, ticketing counters and ticketing machines...",
    "effective_date": "2017-04-19",
    "disability_types": ["all"]
}
```

---

## Data Source 2: Government PwD Schemes

### Description
Central and state government welfare schemes specifically designed for Persons with Disabilities, covering financial aid, assistive devices, education, employment, and healthcare.

### Acquisition

| Source | URL | Data Type |
|--------|-----|-----------|
| **MyScheme.gov.in** | https://www.myscheme.gov.in/ | API / Web scraping |
| **DEPwD Portal** | https://disabilityaffairs.gov.in/content/scheme.php | HTML tables |
| **NIMH** | https://nimhindia.gov.in/ | PDF documents |
| **ALIMCO** | https://www.alimco.in/ | PDF/HTML |
| **National Trust** | https://thenationaltrust.gov.in/ | HTML |

### Key Schemes to Include

| Scheme | Ministry | Benefit | Target |
|--------|----------|---------|--------|
| **ADIP** (Assistance to Disabled Persons) | MSJ&E | Assistive devices worth up to ₹10,000 | All PwDs, income < ₹20,000/month |
| **SIPDA** (Scheme for Implementation of PwD Act) | DEPwD | Infrastructure, awareness, training | Institutions/NGOs |
| **DDRS** (Deendayal Disabled Rehabilitation Scheme) | MSJ&E | Grants to NGOs for rehab services | NGOs serving PwDs |
| **National Trust Schemes** | National Trust | Guardianship, respite care, insurance | Autism, CP, MR, MI |
| **Sugamya Bharat Abhiyan** | DEPwD | Accessibility audit and retrofitting | Built environment |
| **Indira Gandhi Disability Pension** | MoRD | ₹300/month (states may add) | BPL PwDs, 18+ years |
| **Scholarship for PwD Students** | MSJE | ₹500-1200/month | Students with disabilities |
| **NHFDC Loans** | NHFDC | Low-interest loans up to ₹25 lakh | PwD entrepreneurs |
| **Reservation in Employment** | DoPT | 4% reservation in govt jobs | Benchmark disability (40%+) |
| **Income Tax Exemption u/s 80U** | MoF | ₹75,000-₹1,25,000 deduction | PwDs with 40%+ disability |

### Schema per Scheme

```json
{
    "scheme_id": "adip-2014",
    "scheme_name": "Assistance to Disabled Persons for Purchase/Fitting of Aids and Appliances (ADIP)",
    "ministry": "Ministry of Social Justice and Empowerment",
    "disability_types": ["locomotor", "visual", "hearing", "intellectual"],
    "min_disability_pct": 40,
    "max_income": 240000,
    "eligible_states": ["all"],
    "age_range": {"min": 0, "max": 999},
    "gender": "all",
    "benefit_type": "equipment",
    "benefit_amount": "Assistive devices/aids worth up to ₹10,000. For expensive devices like motorized wheelchair, ADIP covers up to ₹6,000 and NGO/State covers the rest.",
    "documents_required": [
        "Disability Certificate (40%+)",
        "Income Certificate",
        "Aadhaar Card",
        "Passport-size photographs",
        "Prescription from registered medical practitioner"
    ],
    "application_url": "https://www.myscheme.gov.in/schemes/adip",
    "application_deadline": null,
    "description_text": "The ADIP Scheme provides assistive devices and aids to Persons with Disabilities to promote their physical, social, and psychological rehabilitation. The scheme covers hearing aids, wheelchairs, crutches, prosthetics, Braille kits, and more..."
}
```

---

## Data Source 3: DEPwD Circulars & Notifications

### Description
The Department of Empowerment of Persons with Disabilities regularly issues circulars, office memorandums, and notifications that modify, extend, or clarify scheme rules.

### Acquisition
- **Source**: https://disabilityaffairs.gov.in/content/page/notifications.php
- **Format**: PDF documents (need OCR in some cases)
- **Volume**: ~100 active circulars

### Key Circular Types
1. **Scheme extensions** (deadline changes, new beneficiary categories)
2. **UDID rollout updates** (Unique Disability ID card implementation)
3. **Accessibility standards** (building codes, web accessibility)
4. **Employment directives** (reservation, special recruitment drives)
5. **COVID-era relaxations** (still relevant for reference)

### Preprocessing
1. Download PDFs from the DEPwD website
2. Extract text using `pdfplumber` (handles tables better than PyPDF2)
3. Identify circular number, date, and subject from header
4. Tag with relevant disability types and scheme references
5. Flag superseded circulars (to avoid outdated information)

---

## Data Source 4: State-Level Policies

### Description
Each Indian state has its own set of disability policies, additional benefits, and implementation rules that supplement the central RPWD Act.

### Priority States (by PwD population)

| State | PwD Population | Key State Schemes |
|-------|---------------|-------------------|
| Uttar Pradesh | 4.15 million | Divyangjan Pension, Assistive Device Camp |
| Maharashtra | 2.96 million | Sanjay Gandhi Niradhar Yojana |
| Bihar | 2.33 million | Indira Gandhi Disability Pension |
| Andhra Pradesh | 2.27 million | YSR Pension Kanuka |
| West Bengal | 2.02 million | Manabik Pension |
| Madhya Pradesh | 1.55 million | Nishaktjan Pension, Divyangjan Vivah Yojana |
| Rajasthan | 1.56 million | Chief Minister's Special Ability Scholarship |
| Tamil Nadu | 1.18 million | Differently Abled Pension Scheme |
| Karnataka | 1.32 million | Pension for Physically Handicapped |
| Gujarat | 1.09 million | Manav Garima Yojana |

### Acquisition Strategy
- Start with the **top 5 states** by PwD population
- Use state government portal PDFs and web scraping
- Focus on pension schemes, assistive device distribution, and education scholarships

---

## Data Source 5: DDRC & Facility Database

### Description
Physical locations where PwDs can get disability certification, assistive devices, and rehabilitation services.

### Facility Types

| Type | Count (est.) | Purpose |
|------|-------------|---------|
| **DDRC** (District Disability Rehabilitation Centre) | ~300 | Assessment, certification, aids |
| **CRC** (Composite Regional Centre) | ~20 | Advanced rehabilitation |
| **ALIMCO Depot** | ~25 | Assistive device manufacturing/distribution |
| **Government Hospitals** (with disability wing) | ~500 | Medical certification |
| **NIMH/National Institutes** | ~7 | Specialized institutes |

### Acquisition
- **DDRCs**: Department of Empowerment of PwD website, state health department directories
- **ALIMCO**: https://www.alimco.in/WriteReadData/CircularDocuments/ALIMCO-Camp.aspx
- **Hospitals**: National Health Mission district hospital database

### Schema

```json
{
    "facility_id": "ddrc-mh-pune",
    "name": "District Disability Rehabilitation Centre, Pune",
    "type": "DDRC",
    "address": "Civil Hospital Campus, Aundh, Pune - 411007",
    "district": "Pune",
    "state": "Maharashtra",
    "latitude": 18.5578,
    "longitude": 73.8078,
    "phone": "+91-20-25897654",
    "services": ["disability_certification", "physiotherapy", "hearing_aid_fitting", "counselling"],
    "operating_hours": "Mon-Sat, 9:00 AM - 5:00 PM"
}
```

---

## Data Source 6: Scheme Application Templates

### Description
Pre-formatted application letter templates for common schemes, used as few-shot examples for Param-1.

### Templates to Create

| Template | Use Case |
|----------|----------|
| `application_adip.txt` | ADIP scheme assistive device application |
| `application_pension.txt` | Disability pension application |
| `application_scholarship.txt` | PwD scholarship application |
| `application_employment.txt` | Government job reservation application |
| `grievance_delay.txt` | Grievance for delayed scheme benefit |
| `grievance_rejection.txt` | Grievance for wrongful rejection |
| `rti_scheme_status.txt` | RTI for scheme application status |
| `rti_fund_allocation.txt` | RTI for disability fund allocation |

---

## Data Preparation Pipeline

### End-to-End Flow

```
┌──────────────┐
│  Raw Sources  │
│  (PDF, HTML,  │
│   JSON, CSV)  │
└──────┬───────┘
       │
       ▼
┌──────────────────────────────────────────────┐
│  Step 1: EXTRACTION                          │
│                                               │
│  PDF → pdfplumber.extract_text()             │
│  HTML → BeautifulSoup + requests             │
│  JSON → direct load                          │
│  CSV → pandas.read_csv()                     │
│                                               │
│  Output: Raw text strings with metadata      │
└──────────────────────┬───────────────────────┘
                       │
                       ▼
┌──────────────────────────────────────────────┐
│  Step 2: CLEANING (PySpark)                  │
│                                               │
│  • Remove headers/footers/page numbers       │
│  • Fix OCR errors (common: 'l' → '1', etc.) │
│  • Normalize whitespace                       │
│  • Expand abbreviations:                     │
│    - "Govt." → "Government"                  │
│    - "PwD" → "Person with Disability"        │
│    - "Sec." → "Section"                      │
│    - "u/s" → "under Section"                 │
│  • Remove watermarks and stamps text         │
│  • Standardize date formats (DD/MM/YYYY)     │
│                                               │
│  Output: Clean text with preserved structure │
└──────────────────────┬───────────────────────┘
                       │
                       ▼
┌──────────────────────────────────────────────┐
│  Step 3: METADATA EXTRACTION (PySpark)       │
│                                               │
│  • Section number extraction (regex)         │
│  • Scheme name identification                │
│  • Disability type tagging:                  │
│    Keywords → disability category mapping    │
│    "blind/visual" → "visual"                 │
│    "deaf/hearing" → "hearing"                │
│    "wheelchair/locomotor" → "locomotor"      │
│    "autism/intellectual" → "intellectual"     │
│    "mental illness" → "psychosocial"         │
│  • Date extraction                           │
│  • State identification                      │
│                                               │
│  Output: Structured records with tags        │
└──────────────────────┬───────────────────────┘
                       │
                       ▼
┌──────────────────────────────────────────────┐
│  Step 4: CHUNKING                            │
│                                               │
│  • Split by paragraph boundaries first       │
│  • Merge short paragraphs into ~400-word     │
│    chunks                                     │
│  • 50-word overlap between chunks            │
│  • Preserve section metadata per chunk       │
│  • Assign unique chunk_id                    │
│                                               │
│  Output: ~3,000-5,000 chunks in Delta Lake   │
└──────────────────────┬───────────────────────┘
                       │
                       ▼
┌──────────────────────────────────────────────┐
│  Step 5: EMBEDDING                           │
│                                               │
│  • MiniLM-L6-v2 batch encoding               │
│  • 384 dimensions, normalized                │
│  • ~25 seconds for 5K chunks on CPU          │
│                                               │
│  Output: Embeddings stored in Delta Lake     │
└──────────────────────┬───────────────────────┘
                       │
                       ▼
┌──────────────────────────────────────────────┐
│  Step 6: INDEXING                            │
│                                               │
│  • Build FAISS IndexFlatIP                   │
│  • Save to DBFS                              │
│  • Save chunk-to-metadata mapping            │
│                                               │
│  Output: faiss_index.bin + metadata.pkl      │
└──────────────────────────────────────────────┘
```

### Disability Type Tagging Reference

The RPWD Act 2016 recognizes **21 disability types** grouped into categories:

| Category | Disabilities | Keywords for Auto-Tagging |
|----------|-------------|--------------------------|
| **Physical** | Locomotor, Leprosy Cured, Dwarfism, Acid Attack Victims | wheelchair, mobility, locomotor, limb, polio, leprosy, dwarfism, acid attack |
| **Visual** | Blindness, Low Vision | blind, visual, sight, vision, eye, braille |
| **Hearing** | Deaf, Hard of Hearing | deaf, hearing, cochlear, sign language, audiological |
| **Speech** | Speech and Language Disability | speech, language, stammer, mute |
| **Intellectual** | Intellectual Disability, Specific Learning Disabilities | intellectual, learning disability, dyslexia, dyscalculia |
| **Developmental** | Autism Spectrum Disorder | autism, ASD, spectrum |
| **Mental** | Mental Illness | mental illness, psychosocial, psychiatric, schizophrenia |
| **Neurological** | Cerebral Palsy, Multiple Sclerosis, Thalassemia, etc. | cerebral palsy, MS, thalassemia, sickle cell, hemophilia, muscular dystrophy |
| **Blood** | Haemophilia, Thalassemia, Sickle Cell Disease | blood disorder, haemophilia, thalassemia, sickle cell |
| **Multiple** | Multiple Disabilities | multiple disabilities, more than one |

---

## Schema Definitions

### Unified Document Schema (Delta Lake)

```sql
CREATE TABLE samarthvaani.legal_documents (
    doc_id          STRING      NOT NULL,
    source          STRING      NOT NULL,     -- 'RPWD Act 2016', 'ADIP Scheme', etc.
    section         STRING,                    -- Section/Chapter number
    title           STRING,                    -- Human-readable title
    raw_text        STRING      NOT NULL,     -- Full original text
    effective_date  DATE,                      -- Date of enactment/notification
    disability_types ARRAY<STRING>,           -- Tagged disability categories
    scheme_name     STRING,                    -- Associated scheme (nullable)
    state           STRING      DEFAULT 'central', -- Central or state name
    document_type   STRING,                    -- act/scheme/circular/notification/template
    is_active       BOOLEAN     DEFAULT TRUE  -- False for superseded documents
)
USING DELTA
LOCATION 'dbfs:/delta/samarthvaani/legal_documents';

CREATE TABLE samarthvaani.document_chunks (
    chunk_id        BIGINT      NOT NULL,
    doc_id          STRING      NOT NULL,
    source          STRING      NOT NULL,
    section         STRING,
    title           STRING,
    chunk_text      STRING      NOT NULL,
    chunk_index     INT         NOT NULL,
    word_count      INT,
    disability_types ARRAY<STRING>,
    scheme_name     STRING,
    embedding       ARRAY<FLOAT>              -- 384-dim vector
)
USING DELTA
LOCATION 'dbfs:/delta/samarthvaani/document_chunks';

CREATE TABLE samarthvaani.schemes_metadata (
    scheme_id           STRING      NOT NULL,
    scheme_name         STRING      NOT NULL,
    ministry            STRING,
    disability_types    ARRAY<STRING>,
    min_disability_pct  INT,
    max_income          INT,
    eligible_states     ARRAY<STRING>,
    age_min             INT,
    age_max             INT,
    gender              STRING      DEFAULT 'all',
    benefit_type        STRING,
    benefit_amount      STRING,
    documents_required  ARRAY<STRING>,
    application_deadline DATE,
    application_url     STRING,
    is_active           BOOLEAN     DEFAULT TRUE
)
USING DELTA
LOCATION 'dbfs:/delta/samarthvaani/schemes_metadata';

CREATE TABLE samarthvaani.facilities (
    facility_id     STRING      NOT NULL,
    name            STRING      NOT NULL,
    type            STRING      NOT NULL,
    address         STRING,
    district        STRING,
    state           STRING,
    latitude        DOUBLE,
    longitude       DOUBLE,
    phone           STRING,
    services        ARRAY<STRING>,
    operating_hours STRING
)
USING DELTA
LOCATION 'dbfs:/delta/samarthvaani/facilities';
```

---

## Chunking Strategy Deep-Dive

### Why 400 Words?

| Chunk Size | Pros | Cons |
|-----------|------|------|
| **100 words** | Very precise retrieval | Loses context, too many chunks |
| **200 words** | Good precision | May split important clauses |
| **400 words** ✅ | Balances precision and context | Optimal for 2048-token context |
| **800 words** | Full section context | Too broad, dilutes relevance |
| **1000+ words** | Full chapter context | FAISS retrieval quality degrades |

### Why 50-Word Overlap?

Overlap prevents information loss at chunk boundaries. Example:

**Without overlap:**
```
Chunk 1: "...the Government shall provide transport concession to"
Chunk 2: "persons with benchmark disabilities in the form of..."
```
A query about "transport concession for benchmark disabilities" would miss both chunks!

**With 50-word overlap:**
```
Chunk 1: "...the Government shall provide transport concession to persons with benchmark disabilities in the form of..."
Chunk 2: "...transport concession to persons with benchmark disabilities in the form of free bus passes..."
```
Now both chunks contain the complete relevant sentence.

### Section-Aware Chunking

Instead of blindly splitting every 400 words, the chunker respects document structure:

```python
def section_aware_chunk(text, section_markers, chunk_size=400, overlap=50):
    """
    Split text at section boundaries first, then apply word-based chunking.
    This ensures no chunk spans two unrelated sections.
    """
    sections = split_by_sections(text, section_markers)
    all_chunks = []
    
    for section in sections:
        if len(section['text'].split()) <= chunk_size:
            # Small section: keep as single chunk
            all_chunks.append(section)
        else:
            # Large section: apply word-based chunking with overlap
            sub_chunks = word_chunk(section['text'], chunk_size, overlap)
            for i, sub in enumerate(sub_chunks):
                chunk = section.copy()
                chunk['text'] = sub
                chunk['chunk_index'] = i
                all_chunks.append(chunk)
    
    return all_chunks
```

---

## Data Quality Checklist

Before moving to the embedding stage, verify:

- [ ] **Completeness**: All 102 sections of the RPWD Act are extracted
- [ ] **Accuracy**: Spot-check 10 random chunks against the original PDF
- [ ] **No Duplicates**: Each section appears only once (check `doc_id` uniqueness)
- [ ] **Metadata Integrity**: Every chunk has `source`, `section`, and `disability_types`
- [ ] **Chunk Size Distribution**: 90% of chunks are between 200-500 words
- [ ] **Encoding**: All text is UTF-8 (important for Hindi/regional language content)
- [ ] **Active Flags**: Superseded circulars are marked `is_active = FALSE`
- [ ] **Disability Tagging**: At least 80% of chunks have non-empty `disability_types`
- [ ] **Scheme Linking**: Every scheme in `schemes_metadata` has corresponding chunks in `document_chunks`
- [ ] **Facility Coordinates**: All facilities have valid latitude/longitude
