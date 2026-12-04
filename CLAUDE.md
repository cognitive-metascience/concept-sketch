# CLAUDE.md

This file documents the ConceptSketch project for future development.

## Current Status

✅ **v2.0 (BlackLab 5.0)**

### What Works
- Corpus indexing with CoNLL-U format (POS tagging via UDPipe or Stanza)
- BlackLab 5.0 corpus queries (BCQL), including dependency arcs as relations
- logDice scoring for collocation ranking
- 4 grammatical relations: ADJ_PREDICATE, ADJ_MODIFIER, SUBJECT_OF, OBJECT_OF
- REST API with semantic field exploration
- Web UI with D3.js force-directed graphs
- **Single-seed and multi-seed semantic field exploration**

### Limitations (See README.md)
- ❌ No agreement rules (no noun-adjective gender/number matching)
- ❌ Only 4 grammatical relations
- ❌ Limited morphological analysis
- ⚠️ Depends on input corpus quality

---

## Build & Deployment

### Prerequisites
```bash
Java 21
Maven 3.6+
(BlackLab 5.0.0 and Lucene 9.11.1 come from Maven Central; no install script is needed)
Python 3 (for web server)
UDPipe 2 (optional, for corpus tagging)
```

### Build
```bash
mvn clean package
```

### Deploy (3 services)
```bash
# Terminal 1: API Server
java -jar target/concept-sketch-2.0.0-SNAPSHOT-shaded.jar server --index d:\corpus_74m\index-hybrid --port 8080

# Terminal 2: Web UI (static server)
python -m http.server 3000 --directory webapp

# Terminal 3: Browser
# Open http://localhost:3000
```

### CLI Commands

See `src/main/java/pl/marcinmilkowski/word_sketch/Main.java`:

```bash
java -jar concept-sketch.jar blacklab-index --input corpus.conllu --output data/index/
java -jar concept-sketch.jar blacklab-query --index data/index/ --lemma house
java -jar concept-sketch.jar terms --index data/index/ --out terms.tsv
java -jar concept-sketch.jar server --index data/index/ --port 8080
```

### Indexing pipeline

CoNLL-U -> chunk files (`ConlluConverter.splitConlluChunks`, 10 000 sentences per file) ->
BlackLab's native `conll-u` reader via the format `conllu-deps.blf.yaml` (project root,
found with `--format-dir`). HEAD/DEPREL are indexed as dependency relations and sentences
as `<s>` spans. `BlackLabConllUIndexer` indexes a directory with the glob `*.conllu`, a
single file as is.

### Capture labels

Grammar patterns use `1:` (headword) and `2:` (collocate), the Sketch Engine convention.
`utils/BcqlLabels` translates them to the BlackLab capture names `head:` and `coll:` when
a pattern is parsed (`CollocateQueryHelper.parse`); text inside quoted strings is untouched.

---

## API Endpoints

### REST API (Port 8080)

| Endpoint | Purpose |
|----------|---------|
| `GET /health` | Server health |
| `GET /api/sketch/{lemma}` | Full word sketch (all surface relations) |
| `GET /api/sketch/{lemma}/{relation}` | Specific surface grammatical relation |
| `GET /api/sketch/{lemma}/dep` | Full dependency sketch |
| `GET /api/sketch/{lemma}/dep/{deprel}` | Specific dependency relation |
| `GET /api/relations` | List available surface relations |
| `GET /api/relations/dep` | List available dependency relations |
| `GET /api/semantic-field/explore` | Single-seed semantic field exploration |
| `GET /api/semantic-field/explore-multi` | Multi-seed semantic field exploration |
| `GET /api/semantic-field` | Semantic field comparison across nouns |
| `GET /api/semantic-field/examples` | Concordance examples for adjective-noun pair |
| `GET /api/concordance/examples` | Concordance examples for a word pair |
| `POST /api/visual/radial` | Render radial plot (SVG) |
| `POST /api/bcql` | Execute arbitrary BCQL query |
| `GET /api/terms` | Ranked term candidates (frames, C-value, dispersion, examples) |

### Multi-Seed Endpoint

```bash
curl "http://localhost:8080/api/semantic-field/explore-multi?seeds=theory,model,hypothesis&relation=adj_predicate&top=10"
```

Requires:
- `seeds`: Comma-separated nouns (min 2)
- `relation`: adj_predicate, adj_modifier, subject_of, object_of
- `top`, `min_logdice`, `min_shared`: Optional parameters

---

## Code Structure

```
src/main/java/pl/marcinmilkowski/word_sketch/
├── Main.java                           # CLI entry point
├── api/
│   ├── ComparisonResponseAssembler.java  # Builds JSON responses for comparison results
│   ├── ConcordanceHandlers.java        # Handlers for concordance/examples endpoints
│   ├── CorpusQueryHandlers.java        # Handler for BCQL corpus query endpoint
│   ├── ExplorationHandlers.java        # Handlers for semantic field exploration endpoints
│   ├── ExploreResponseAssembler.java   # Builds JSON response maps for exploration results
│   ├── HttpApiUtils.java               # HTTP utilities: sendJsonResponse, readBodyWithSizeLimit, parseQueryParams
│   ├── ExportUtils.java                # CSV export utilities
│   ├── RequestEntityTooLargeException.java  # RuntimeException for HTTP 413 responses
│   ├── SketchHandlers.java             # Handlers for word sketch endpoints
│   ├── SketchResponseAssembler.java    # Builds JSON responses for word sketch results
│   ├── VisualizationHandlers.java      # Handler for radial plot endpoint
│   └── WordSketchApiServer.java        # REST API server (14+ endpoints)
├── config/
│   ├── GrammarConfig.java              # Immutable grammar configuration (relations, version)
│   ├── GrammarConfigLoader.java        # Loads grammar config from JSON; throws IAE for invalid config
│   ├── RelationConfig.java             # Single relation: pattern, deprel derivation
│   └── RelationUtils.java              # Relation validation, pattern building, alias resolution
├── exploration/
│   ├── CollocateProfileComparator.java # Compares adjective profiles across seed nouns
│   ├── ExplorationException.java       # Unchecked exception for corpus access failures in exploration
│   ├── MultiSeedExplorer.java          # Multi-seed semantic field exploration
│   ├── SemanticFieldExplorer.java      # Coordination facade (single-seed, multi-seed, comparison, examples)
│   ├── SingleSeedExplorer.java         # Core single-seed exploration algorithm
│   └── spi/
│       └── ExplorationService.java     # Public SPI interface for all exploration operations
├── indexer/
│   └── blacklab/
│       ├── BlackLabConllUIndexer.java  # CoNLL-U corpus indexer for BlackLab
│       └── ConlluConverter.java        # Splits CoNLL-U into chunk files for the native reader
├── model/
│   ├── PosGroup.java                   # POS group enum: NOUN, VERB, ADJ, ADV, OTHER
│   ├── RelationType.java               # Enum: SURFACE | DEP
│   └── exploration/
│       ├── CollocateProfile.java       # Adjective collocate profile for SEF comparison
│       ├── ComparisonResult.java       # Result DTO for compareCollocateProfiles()
│       ├── CoreCollocate.java          # High-coverage shared collocate
│       ├── DiscoveredNoun.java         # Noun discovered via shared adjectives
│       ├── Edge.java                   # Graph edge for D3.js visualization
│       ├── ExplorationOptions.java     # Base options for SEF exploration
│       ├── ExplorationResult.java      # Top-level result DTO for SEF exploration
│       ├── FetchExamplesOptions.java   # Options for fetchExamples
│       ├── FetchExamplesResult.java    # Result DTO for fetchExamples()
│       ├── RelationEdgeType.java       # Enum for edge types in exploration graphs
│       ├── SharingCategory.java        # Enum: FULLY_SHARED, PARTIALLY_SHARED, SPECIFIC
│       └── SingleSeedExplorationOptions.java  # Options for single-seed exploration
│   └── sketch/
│       ├── CollocateResult.java        # A single collocate hit with sentence context
│       ├── ConcordanceResult.java      # A concordance (KWIC) result entry
│       ├── BcqlPage.java               # One page of BCQL hits with total count
│       ├── ConcordanceHit.java         # A single concordance hit
│       └── WordSketchResult.java       # Top-level word sketch result with logDice score
├── query/
│   ├── BlackLabQueryExecutor.java      # BlackLab-backed query executor
│   ├── BlackLabSnippetParser.java      # Parses BlackLab XML snippets
│   ├── CollocateQueryHelper.java       # Low-level collocate frequency/example lookup
│   ├── QueryExecutor.java              # Wide query executor interface (extends SPI ports)
│   └── spi/
│       ├── CollocateQueryPort.java     # Narrow SPI: collocate-frequency-focused queries
│       └── SketchQueryPort.java        # Narrow SPI: word-sketch-pattern queries
├── utils/
│   ├── BcqlLabels.java                 # 1:/2: -> head:/coll: capture-label translation
│   ├── CqlUtils.java                   # CQL parsing: splitCqlTokens, escapeForRegex
│   ├── JsonUtils.java                  # JSON serialization helpers
│   ├── LogDiceUtils.java               # logDice scoring
│   └── MathUtils.java                  # Math utilities: round2dp
└── viz/
    └── RadialPlot.java                 # Radial plot data builder
```

---

## Key Implementation Details

### Terminology extraction (`terminology/`)

`TermExtractor` runs the BCQL frames of `grammars/term_frames.json` (label `2:` = head noun; the `1:`/`2:`
labels are renamed to the BlackLab captures `head`/`coll` as for all grammars), reads the sentence around each
head from the forward index (`word`, `lemma`, `pos`, `deprel`, `head`, `wordnum`), and `TermSpanBuilder` rebuilds the
noun phrase. `CValueScorer` computes nested C-value (each occurrence counts for all word-suffixes), strata by length
(1, 2, 3+) and reciprocal-rank fusion; `DispersionScorer` is the rate-normalised entropy over groups from
`ArticleMetadata` (`articles.tsv`, joined by the stored `fromInputFile`). Sentences are limited to the sections
in `TermRequest` (`<s section=...>`); back matter is excluded by default. Served at `GET /api/terms` and by the
`terms` CLI command.

### Grammatical Relations

| Relation | Pattern | Example |
|----------|---------|---------|
| ADJ_PREDICATE | X is ADJ | "theory is correct" |
| ADJ_MODIFIER | ADJ X | "correct theory" |
| SUBJECT_OF | X VERBs | "theory suggests" |
| OBJECT_OF | VERB X | "develop theory" |

### Multi-Seed Exploration (SemanticFieldExplorer.java)

1. For each seed, find collocates using specified relation
2. Calculate intersection (common collocates)
3. Return all edges with sources/targets for visualization

### logDice Scoring

```
logDice = log₂(2 * f(A,B) / (f(A) + f(B))) + 14
```

Range: 0-14 (14 = perfect association)

---

## Testing

```bash
# All tests
mvn test

# Specific test class
mvn test -Dtest=BlackLabSnippetParserTest

# With output
mvn test -X
```

Tests build a small BlackLab index from `src/test/resources/fixtures/` (see
`testsupport/MiniIndexFixture`); the full suite takes several minutes.

---

## Development Notes

### Common Debugging

**Index location:** e.g. `d:\corpus_74m\index-hybrid/` is a BlackLab index directory
(Lucene segments plus BlackLab metadata); inspect it through the server or `blacklab-query`.

**Server logs:** Run with `--debug` or check console output

**API testing:** Use curl or Postman

### Performance Tuning

- Max heap: `-Xmx2g` or more for large indexes
- The shaded jar needs `Multi-Release: true` in its manifest (set in `pom.xml`) so Lucene's Java 21 MMap provider is found

---

## For v2.0

Planned improvements:
- ✅ Multi-seed exploration
- ❌ Agreement rules (noun-adj matching)
- ❌ Additional relations (possessive, comparative)
- ❌ Morphological decomposition
- ❌ Word sense disambiguation

---

## Documentation

- **README.md** - User guide (indexing, querying, API, examples)
- **MULTI_SEED_EXPLORATION.md** - Multi-seed feature details
- **plans/concept-sketch-spec.md** - Technical specification (comprehensive architecture and implementation details)

---

## Key Components

- **[Main.java](src/main/java/pl/marcinmilkowski/word_sketch/Main.java)**: CLI entry point
- **[api/WordSketchApiServer.java](src/main/java/pl/marcinmilkowski/word_sketch/api/WordSketchApiServer.java)**: REST API server (14 endpoints)
- **[api/ExplorationHandlers.java](src/main/java/pl/marcinmilkowski/word_sketch/api/ExplorationHandlers.java)**: Semantic field exploration endpoints
- **[api/SketchHandlers.java](src/main/java/pl/marcinmilkowski/word_sketch/api/SketchHandlers.java)**: Word sketch, concordance, and radial endpoints
- **[config/GrammarConfigLoader.java](src/main/java/pl/marcinmilkowski/word_sketch/config/GrammarConfigLoader.java)**: Grammar config loading; throws IAE for invalid config
- **[exploration/SemanticFieldExplorer.java](src/main/java/pl/marcinmilkowski/word_sketch/exploration/SemanticFieldExplorer.java)**: Single-seed and multi-seed SEF coordination
- **[query/BlackLabQueryExecutor.java](src/main/java/pl/marcinmilkowski/word_sketch/query/BlackLabQueryExecutor.java)**: BlackLab-backed query executor with logDice scoring
- **[utils/LogDiceUtils.java](src/main/java/pl/marcinmilkowski/word_sketch/utils/LogDiceUtils.java)**: logDice scoring formula
- **[utils/CqlUtils.java](src/main/java/pl/marcinmilkowski/word_sketch/utils/CqlUtils.java)**: CQL token parsing and regex escaping
- **[grammars/](grammars/)**: Grammar definition files in JSON and m4 macro format

## POS Tagging Pipeline

**Recommended: UDPipe 2** (or Stanza, see `STANZA_GPU.md`) - outputs CoNLL-U format.

## Dependencies

- Java 21
- BlackLab 5.0.0 (Maven Central)
- Apache Lucene 9.11.1 (via BlackLab)
- Jackson (JSON), SLF4J 2.0.7 + Logback
- JUnit 5
