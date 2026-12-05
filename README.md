# ConceptSketch

ConceptSketch is a corpus tool for studying how concepts are used in text. It runs on
[BlackLab 5](https://blacklab.ivdnt.org/), the corpus search engine built on Apache Lucene,
and offers:

- word sketches from surface patterns and dependency parses;
- semantic field exploration;
- terminology extraction;
- a web interface that combines them.

It was built for the language of scientific articles. It works with any corpus in CoNLL-U format.

## Features

- **Word sketches**: 41 surface relations and 28 dependency relations, written as BCQL patterns in
  `grammars/relations.json` and scored by logDice.
- **Dependency queries**: arcs from the parse can be queried directly, e.g.
  `[lemma="hypothesis"] -amod-> []`, through BlackLab's relation search.
- **Article corpora**: a converter splits a tagged stream of journal articles into one document
  per article. It adds section labels (abstract, introduction, methods, results, discussion,
  conclusion, back matter) and article metadata taken from the JATS XML originals, so searches can
  be restricted by section, specialty or year.
- **Terminology extraction**: term candidates come from six dependency frames. They are ranked by
  nested C-value, with dispersion across groups of articles and example sentences.
- **Semantic field exploration**: from one or more seed nouns to the nouns that share their
  collocates.
- **Concordances**: example sentences for any word pair, and paged results for any BCQL query.
- **REST API and web interface**: one HTTP server and a single-page D3.js application, with radial
  plots and CSV/XML export.

## Quick start

### Prerequisites

- Java 21
- Maven 3.6+
- Python 3, to serve the web page and (optionally) to tag text with Stanza

### 1. Build

```bash
mvn clean package
```

This produces `target/concept-sketch-2.0.0-SNAPSHOT-shaded.jar`. BlackLab 5.0.0 and Lucene 9.11.1
come from Maven Central. Run the first build online: `mvn -o` (offline) fails on any machine
whose local repository (`~/.m2`, or `%USERPROFILE%\.m2` on Windows) does not yet hold them.

### 2. Get a corpus

A ready-made tagged and indexed corpus is available:

- Frontiers in Psychology Corpus, <https://doi.org/10.18150/4LJ9WD>

It covers 2010–2021, before AI-generated papers became common, and is large enough to show how
contemporary psychology uses its concepts.

To index your own text, tag it first with any tool that writes CoNLL-U. The project includes a
Stanza script that uses a GPU when one is available:

```bash
python tag_with_stanza.py --download --lang en          # one-time model download
python tag_with_stanza.py --input corpus.txt --output corpus.conllu --lang en
```

See [STANZA_GPU.md](STANZA_GPU.md) for GPU options. UDPipe 2 works as well:

```bash
udpipe --tokenize --tag --parse --output=conllu english.udpipe corpus.txt > corpus.conllu
```

### 3. Index

Run from the project root, so that `--format-dir .` finds `conllu-deps.blf.yaml`:

```bash
java -jar target/concept-sketch-2.0.0-SNAPSHOT-shaded.jar blacklab-index \
  --input corpus.conllu --output my_index/ --format-dir .
```

A single CoNLL-U file is split into chunks of 10,000 sentences, and each chunk becomes one
BlackLab document; its comment lines are dropped. A directory of `.conllu` files is indexed one
document per file, and sentence comments of the form `# key = value` become attributes of the
sentence span. The article converter below relies on this. `--chunk-dir` keeps the chunks.

### 4. Start the API server

```bash
java -jar target/concept-sketch-2.0.0-SNAPSHOT-shaded.jar server --index my_index/ --port 8080
```

When the index directory contains `articles.tsv` (written by `build-articles`), the server also
serves term extraction (`/api/terms`). `--articles <file>` points to a table elsewhere.

### 5. Open the web interface

```bash
python -m http.server 3000 --directory webapp
```

Then open <http://localhost:3000>. Any port works: the server accepts requests from pages on
`localhost`, `127.0.0.1` or `[::1]` on any port. Serve the page over HTTP rather than opening
`index.html` as a file, because pages loaded from `file://` are refused. To allow a page served
from another host, set the origin explicitly:

```bash
java -Dcors.allow.origin=https://myapp.example.com \
  -jar target/concept-sketch-2.0.0-SNAPSHOT-shaded.jar server --index my_index/ --port 8080
```

---

## Article corpora with sections and metadata

Journal articles usually exist twice: as plain text that was tagged, and as JATS XML that records
headings, abstract, specialty and dates. `build-articles` combines the two without re-tagging:

```bash
java -jar target/concept-sketch-2.0.0-SNAPSHOT-shaded.jar build-articles \
  --conllu tagged.conllu --xml-dir jats/ --output articles/
java -jar target/concept-sketch-2.0.0-SNAPSHOT-shaded.jar blacklab-index \
  --input articles/ --output my_index/ --format-dir .
cp articles/articles.tsv my_index/
```

The converter:

1. splits the tagged stream into articles at each article header, and matches each article to its
   XML file by its position in the stream and a check of its title;
2. writes one CoNLL-U file per article, named after the XML file;
3. drops what is not prose: header fields, headings, figure and table markers, formula
   placeholders, the specialty note, the reference list and the category line;
4. labels every sentence with five comments: `section`, `heading`, `specialty`, `year` and
   `category`.

`section` takes one of the values `abstract`, `intro`, `methods`, `results`, `discussion`,
`conclusion`, `backmatter` or `body`. A heading counts as a section keyword only when the keyword
starts it, so "Experiment 2 Results" is `results`, but "Controversial Findings" is `body`. Words such
as *General* or *Study 2* may come before the keyword. When no heading is recognised, the JATS
`sec-type` of the top-level section decides. The abstract ends with the last sentence that occurs
in the JATS abstract.

`articles.tsv` has one row per article with these columns:

| Column | Content |
|--------|---------|
| `file` | file name |
| `doi` | DOI |
| `year` | publication year |
| `category` | article type, e.g. *Original Research* |
| `specialty` | journal specialty, e.g. *Cognition* |
| `sentences` | number of sentences |
| `title` | article title |

The converter reports articles without XML and XML files without an article. On the Frontiers in
Psychology corpus, 21,082 of 21,083 articles were matched.

In BCQL the sentence attributes restrict any query:

```
[lemma="limitation"] within <s section="discussion"/>
[lemma="model"] -amod-> [] within <s specialty="Cognition" section="intro|discussion"/>
```

---

## Terminology extraction

Term candidates are noun phrases found in six dependency frames, defined in
`grammars/term_frames.json`:

| Frame | Pattern | Example | Hint |
|-------|---------|---------|------|
| `as` | noun introduced by *as* after a verb of framing or use | *treated **as** a heuristic* | link |
| `appos` | noun in apposition | *the drift model, a **sequential sampling model*** | kind |
| `poss` | noun possessed by a proper name | *Cronbach's **alpha coefficient*** | named |
| `by` | noun with a named agent | *the **model** proposed by Smith* | named |
| `this` | subject noun with a demonstrative | ***this model** predicts* | kind |
| `than` | noun contrasted by *rather than* | *a **process** rather than a state* | contrast |

The phrase is rebuilt from the parse. It takes the contiguous `compound` and `amod` modifiers of
the head noun, keeps the modifiers as they appear in the text (lowercased), and takes the head as
its lemma. Generic heads listed under `stopHeads` (*study*, *result*, *data*, units and statistics
symbols, …) are dropped.

- **Ranking** uses nested C-value. Every occurrence also counts for each word-suffix of its term,
  and C(a) = (1 + ln |a|) · max(f(a) − mean f(b), 0), where b ranges over the longer candidates
  that end in a.
- **Length strata**: terms of one, two and three or more words are ranked separately. The default
  list fuses the three rankings by reciprocal rank (k = 60).
- **Thresholds**: candidates found in fewer than `minDocs` documents are dropped.
- **Dispersion** is the entropy of the term's rate per group (its count divided by the group's
  token total), divided by ln K. It is 1 for a term spread evenly over the groups and 0 for a term
  confined to one group. The groups come from a column of `articles.tsv`, `specialty` by default.
- **Back matter** (acknowledgements, funding, notes) is excluded unless requested.

```bash
java -jar target/concept-sketch-2.0.0-SNAPSHOT-shaded.jar terms --index my_index/ \
  --frames as,this --min-docs 3 --top 500 --out terms.tsv
curl 'http://localhost:8080/api/terms?stratum=2&top=8'
curl 'http://localhost:8080/api/terms/frames'
```

On the Frontiers corpus (159.5 million tokens), the six frames yield 1.26 million hits, and one
request takes about 80 s on the server. Repeated requests are cached. The top two-word terms:

| Term | Freq. | Docs | C-value | Dispersion | Main frames |
|------|------:|-----:|--------:|-----------:|-------------|
| dependent variable | 1043 | 793 | 1762.2 | 0.837 | as 879, appos 132 |
| alpha coefficient | 990 | 491 | 1671.1 | 0.484 | poss 951, appos 36 |
| mean age | 825 | 604 | 1395.2 | 0.653 | appos 823 |
| effect size | 737 | 503 | 1241.4 | 0.671 | appos 366, poss 171, this 133 |
| correlation coefficient | 562 | 439 | 944.6 | 0.845 | poss 442, appos 95 |

The TSV has the columns `term`, `length`, `frequency`, `documents`, `cValue`, `dispersion`,
`frames` and `example1`. The REST response has this form:
`{"status":"ok","hits":…,"millis":…,"terms":[{term, length, frequency, documents, cValue, dispersion, frames, groups, examples}]}`.

---

## Web interface

`webapp/index.html` is a single page with five tabs:

1. **Word Sketch**: the collocates of a lemma in every surface relation, with filters for part of
   speech and logDice. Clicking a collocate shows example sentences.
2. **Dependency Sketch**: the same for dependency relations (`nsubj`, `obj`, `amod`, `obl`,
   `conj`, …). All relations of a lemma are counted in one pass over its occurrences, read
   from the forward index, so a full dependency sketch takes about a second instead of one
   BlackLab query per relation. A relation pattern more complex than one arc with POS filters
   is still sent to BlackLab.
3. **Semantic Field Explorer**: single-seed, multi-seed and comparison modes, drawn as a
   force-directed graph.
4. **BCQL Query**: any BCQL query, including dependency arcs and `within` restrictions, as a
   sortable concordance.
5. **Terms**: term extraction with these controls:
   - frames to search, term length, minimum documents, number of terms, grouping column and back
     matter;
   - a sortable, filterable table of the results;
   - for each row, its examples and group counts, plus links to the word sketch of the head noun
     and to a BCQL concordance of the term;
   - CSV export.

![Screenshot of the main screen](screenshot1.png)

The Terms tab, listing two-word terms from the Frontiers corpus:

![Screenshot of the Terms tab](terms.jpeg)

### Radial plots

The collocates of any relation can be drawn as a radial plot. The collocates are ranked by score
and laid out along a spiral, so the strongest sit nearest the centre. Circle size and depth of
colour follow the score within the range of the plotted collocates, which keeps the differences
visible even when the scores are close. The plot shows its title, the relation and a legend that
names the measure and its range, so a downloaded SVG can be read on its own.

The plot below shows the predicative adjectives of *model* (*the model is significant / able /
fit / good / useful …*) in the Frontiers corpus:

![Radial plot of predicative adjectives of "model"](radial-plot.svg)

The Semantic Field Explorer also draws comparison plots for two nouns. Each adjective is placed by
the difference between its logDice with the two nouns and coloured by which noun it goes with
more. The legend names both nouns.

Plots show up to 40 collocates, and the dialog sets how many. They are also available as
`POST /api/visual/radial`, with this body:

```json
{"center": "model", "items": [{"label": "significant", "score": 5.2}],
 "title": "…", "subtitle": "…", "scoreLabel": "logDice",
 "mode": "signed", "positiveLabel": "more with theory", "negativeLabel": "more with model"}
```

All fields except `center` and `items` are optional. `mode`, `positiveLabel` and `negativeLabel`
apply to comparison plots only.

The Semantic Field Explorer:

![Screenshot of the Semantic Field Explorer](semantic-exploration.png)

---

## REST API

| Method | Path | Purpose |
|--------|------|---------|
| GET | `/health` | health check |
| GET | `/api/sketch/{lemma}` | word sketch over all surface relations (`?pos=`, `?head_pos=`) |
| GET | `/api/sketch/{lemma}/{relation}` | one surface relation |
| GET | `/api/sketch/{lemma}/dep` | dependency sketch |
| GET | `/api/sketch/{lemma}/dep/{relation}` | one dependency relation |
| GET | `/api/relations`, `/api/relations/dep` | relation lists |
| GET | `/api/semantic-field/explore` | single-seed exploration (`?seed=&relation=`) |
| GET | `/api/semantic-field/explore-multi` | multi-seed exploration (`?seeds=a,b,c`) |
| GET | `/api/semantic-field/compare` | collocate profiles of several nouns compared |
| GET | `/api/semantic-field/examples` | examples for a seed and collocate |
| GET | `/api/concordance/examples` | examples for a word pair (`?seed=&collocate=&relation=&top=`) |
| POST | `/api/bcql` | any BCQL query, paged (`{"query": …, "limit": …}`) |
| POST | `/api/visual/radial` | radial plot as SVG |
| GET | `/api/terms` | term candidates (`frames`, `stratum`, `minDocs`, `top`, `group`, `includeBackmatter`) |
| GET | `/api/terms/frames` | frames with their BCQL and descriptions |

The sketch endpoints also export CSV and XML (`?format=csv|xml&limit=`).

Examples from the Frontiers corpus:

```bash
curl "http://localhost:8080/api/sketch/theory/noun_adj_predicates"
#  concerned 3.11 · consistent 2.79 · correct 2.59 · able 2.58 · useful 2.43 · false 2.02   (logDice)

curl "http://localhost:8080/api/sketch/hypothesis/dep/dep_amod"
#  null 10.25 · alternative 8.61 · second 8.02 · third 7.57 · first 7.47 · main 6.80

curl "http://localhost:8080/api/concordance/examples?seed=theory&collocate=correct&top=5"

curl -X POST http://localhost:8080/api/bcql -H 'Content-Type: application/json' \
  -d '{"query": "[lemma=\"limitation\"] within <s section=\"discussion\"/>", "limit": 20}'
```

---

## Grammar

Relations live in `grammars/relations.json`. Each relation is a BCQL pattern in which `1:` marks
the head and `2:` the collocate. The server renames these labels to BlackLab captures.

```json
{
  "id": "noun_adj_predicates",
  "name": "Adjectives (predicative)",
  "pattern": "1:[xpos=\"NN.*\"] [lemma=\"be|appear|seem|...\"] 2:[xpos=\"JJ.*\"]",
  "relation_type": "SURFACE"
},
{
  "id": "dep_nsubj",
  "name": "Dependency: nominal subject",
  "pattern": "1:[xpos=\"VB.*\"] -nsubj-> 2:[xpos=\"NN.*\"]",
  "relation_type": "DEP"
}
```

| Field | Meaning |
|-------|---------|
| `id` | identifier used in API paths |
| `name`, `description` | labels shown in the interface |
| `pattern` | BCQL with `1:` (head) and `2:` (collocate) |
| `relation_type` | `SURFACE` (token sequence) or `DEP` (dependency arc) |
| `dual` | optional; `true` for relations symmetric in head and collocate |

The grammar is read when the server starts, so restart the server after editing it.

### BCQL in brief

| Pattern | Meaning |
|---------|---------|
| `[lemma="theory"]` | a token by lemma (values are regular expressions) |
| `[xpos="JJ.*"]`, `[pos="NOUN"]` | Penn tag or Universal POS |
| `[lemma="theory"] []{0,3} [xpos="JJ.*"]` | up to three tokens in between |
| `[lemma="hypothesis"] -amod-> []` | dependency arc from head to dependent |
| `[] -nsubj-> [lemma="model"] ; -cop-> []` | two arcs from one head |
| `[deprel="nsubj"]` | the token's own dependency label |
| `... within <s section="results"/>` | restriction to sentences with an attribute |

See [docs/BCQL_WORD_SKETCH.md](docs/BCQL_WORD_SKETCH.md) and
[docs/BLACKLAB_API_NOTES.md](docs/BLACKLAB_API_NOTES.md).

### Indexed annotations

| Annotation | CoNLL-U column | Forward index |
|------------|----------------|:-------------:|
| `word` | FORM (2) | ✓ |
| `lemma` | LEMMA (3) | ✓ |
| `pos` | UPOS (4) | ✓ |
| `xpos` | XPOS (5) | ✓ |
| `deprel` | DEPREL (8) | ✓ |
| `wordnum` | ID (1) | ✓ |
| `head` | HEAD (7) | ✓ |
| `feats`, `deps`, `other` | FEATS, DEPS, MISC | — |

Dependencies are also indexed as BlackLab relations of class `dep`, and sentences as `s` spans.
`wordnum` and `head` are forward-indexed so that term extraction can rebuild phrases from the tree.

### logDice

```
logDice = 14 + log₂(2 · f(A,B) / (f(A) + f(B)))
```

f(A,B) is the frequency of the pair in the relation, and f(A) and f(B) are the corpus
frequencies of head and collocate. The maximum is 14. The score does not depend on corpus size,
so it can be compared across corpora.

---

## Command line

```
build-articles --conllu <tagged.conllu> --xml-dir <jats-dir> --output <dir>
blacklab-index --input <file.conllu|dir> --output <index-dir> [--format-dir .] [--chunk-dir <dir>]
blacklab-query --index <dir> --lemma <word> [--deprel <rel>] [--min-logdice <n>] [--limit <n>]
terms          --index <dir> --out <terms.tsv> [--articles <file>] [--frames a,b] [--min-docs <n>]
               [--top <n>] [--stratum 1|2|3] [--group <column>] [--include-backmatter]
server         --index <dir> [--port <port>] [--articles <articles.tsv>]
```

`java -jar target/concept-sketch-2.0.0-SNAPSHOT-shaded.jar help` prints the details.

---

## Project structure

```
src/main/java/pl/marcinmilkowski/word_sketch/
├── Main.java              command-line entry point
├── api/                   HTTP server and handlers (sketch, exploration, concordance, BCQL,
│                          visualisation, terms), JSON/CSV/XML assembly, CORS
├── config/                grammar loading and validation
├── corpus/                article converter: JATS reader, section classifier, corpus builder
├── exploration/           single- and multi-seed semantic field exploration, profile comparison
├── indexer/blacklab/      CoNLL-U chunking and BlackLab indexing
├── model/                 result and option records
├── query/                 BlackLab query executor and snippet parsing
├── terminology/           frames, phrase builder, nested C-value, dispersion, extractor
├── utils/                 BCQL helpers, logDice, JSON
└── viz/                   radial plot
grammars/relations.json    word-sketch relations
grammars/term_frames.json  terminology frames and stop heads
conllu-deps.blf.yaml       BlackLab input format
webapp/index.html          web interface
docs/                      BlackLab 5 notes and BCQL word-sketch notes
```

---

## Development

```bash
mvn test
```

The suite has about 540 tests. They build small BlackLab indexes from fixtures in
`src/test/resources/fixtures/` and cover:

- grammar loading and BCQL label handling;
- the sketch, dependency, exploration, concordance, BCQL, export, visualisation and terms
  endpoints;
- the article converter and the section classifier;
- phrase building, C-value and dispersion;
- CORS.

The single-pass dependency sketch is tested against BlackLab's own relation queries on two
real articles (`fixtures/dep-corpus`). For a check on the full corpus,
`scripts/dep_sketch_sanity.py capture` saves the dependency sketches of ten nouns from a
running server and `compare` reports any later difference. The saved sketches belong to one
index, so they live in `diagnostics/dep-sketch-sanity/`, which git ignores.

Further documentation:

- [MULTI_SEED_EXPLORATION.md](MULTI_SEED_EXPLORATION.md)
- [STANZA_GPU.md](STANZA_GPU.md)
- `plans/`: the migration plan to BlackLab 5 and the original specification.
