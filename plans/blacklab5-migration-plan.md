# Plan: ConceptSketch on BlackLab 5.0, article metadata, terminology extraction

Repo: `D:\git\word-sketch-lucene` (WSL `/mnt/d/git/word-sketch-lucene`), Java 21, Maven, currently BlackLab 4.0.0.
Corpus: `D:\corpora_philsci\fpsyg_filtered_tagged.conllu` (15 GB, Stanza UD v2), XML in `D:\corpora_philsci\frontiers\ftp.frontiersin.org\fpsyg\` (21,084 JATS files).

## Facts the plan rests on

- **Uncommitted work.** The working tree holds an unfinished dependency migration on 4.0. It touches pom, `BlackLabQueryExecutor`, `ConlluConverter`, `RelationConfig`, `relations.json` (now in arc syntax), `Main`, tests and webapp, and adds an untracked `conllu-deps.blf.yaml`.
  - That work built `fpsyg_index_deps`, but the server runs `fpsyg_index`.
  - It includes the `liftArcTargetPosConstraint` workaround for the 4.x bug that drops relation matches when the arc target has a token constraint.
  - It adds `lucene-sandbox 8.11.1` to the pom.
  - Raw diffs are inflated by CRLF changes; the real change is about 274/44 lines.
- **BlackLab 5.0.0** is in `~/.m2`, from Maven Central (5.0.1 exists but is not downloaded). It targets Java 17 and Lucene 9.11.1.
  - `QueryInfo` and `QueryExecutionContext` are removed.
  - `Hits` moved to `results.hits`; `Kwics`/`Concordances` to `results.hitresults`; `DocResults` to `results.docs`.
  - New `BLQueryParser`.
  - New codec `BlackLab50`; whether 5.0 reads 4.0 indexes is unverified.
- **Relation syntax in 5.0 BCQL:** `A -rel-> B`, root `^--> B`, `;` for several children, `!-rel->`, `R:-rel->`, `rspan()`, `rcapture()`.
- **Neither existing index has articles as documents.** Documents are 10,000-sentence chunks with comments dropped, and there is no metadata.
  - Article boundaries are recoverable from "Journal Information" (21,083) and the `DOI:` line. There are 21,084 XML files; one mismatch must be found by DOI.
  - XML gives the DOI, the article category (`<subject>`, e.g. Original Research or Opinion), `pub-date`, the specialty (only in `fn-type="other"` text), and `<sec>` titles.
  - `sec-type` is only sometimes present.
  - The converted texts keep headings (Introduction, Discussion, Acknowledgments, References) as standalone lines, so headings appear as one-line `# text` sentences.

**Consequence.** Metadata and section tags require one re-index, which should be done on 5.0. Surface-form spans do not, because `word` is already indexed next to `lemma`.

## Phase 0: housekeeping (no behaviour change)

1. Normalize line endings (`.gitattributes`, `* text=auto`) so diffs are readable.
2. Commit the current work in progress on branch `deps-bl4-wip`, as is, for safety. Then branch `blacklab5` from it, since that work already moves relations to arc syntax.
3. Record the baseline: run `mvn test` and save the pass/fail list.

## Phase 1: BlackLab 5.0 migration, test-driven

### 1a. Tests first (on 4.0, red where 4.0 is wrong)

- **New fixture** `src/test/resources/fixtures/mini-corpus/`: 2–3 small CoNLL-U documents with known arcs.
  - Required constructions: "X serves as a heuristic", "the toy model, a framework that", "Craver's (2007) sketch", "the taxonomy proposed by Chun", "rather than a model", "This framework predicts".
  - Required tokens: one hit with an `xpos`-constrained arc target, which triggers the 4.x bug.
  - Add metadata (doi, year, specialty, category) and a section heading.
- **New `test/.../support/MiniIndexFixture`**: builds a temporary BlackLab index from the fixture with `conllu-deps.blf.yaml` (`@TempDir`, built once per class). No test builds a real index today, so this is the core addition.
- **New `BlackLabIndexContractTest`**, run against the fixture index:
  - the index opens, and indexing reports 0 errors;
  - surface CQL concordance (`[lemma="model"]`) has the expected count and snippet attributes (`lemma`, `xpos`, `deprel`);
  - BCQL arc `_ -nsubj-> _` has the expected count;
  - an arc with a target constraint, `[lemma="serve"] -obl-> [xpos="NN"]`, matches. This is expected red on 4.0 and is the reason for the workaround;
  - `^--> _` root query;
  - capture grouping (`HitPropertyCaptureGroup` on capture 2) gives the expected lemma×xpos groups;
  - `termFrequencies` for a lemma;
  - document metadata: a filter and a group by `specialty`. Red until Phase 2a;
  - `within <s/>`, and a section span, `within <sec type="intro"/>` or the equivalent. Red until Phase 2a.
- **Extend the existing tests:** `DependencySketchTest` and `BlackLabQueryExecutorIntegrationTest` switch from stubs to the fixture where they need real hits. `BlackLabConllUIndexerTest` drops its skip-if-missing-YAML guard, because the YAML is now in the repo.

### 1b. Migrate (make the tests green on 5.0)

- **pom:**
  - `blacklab.version` → 5.0.0 (5.0.1 if it resolves), from Central;
  - remove `lucene-sandbox 8.11.1` (BlackLab 5 brings Lucene 9.11.1), the GitHub fallback profile, and `install-blacklab.*`;
  - keep Java 21.
- **Call sites, in four files:** `BlackLabQueryExecutor`, `CollocateQueryHelper`, `BlackLabConllUIndexer`, and the BlackLab imports in tests.
  - package moves (`Hits`, `Concordances`, `DocResults`);
  - `QueryInfo.create(...)` → the 5.0 equivalent (`index.find(query, searchSettings)` or similar; check against the jar's javadoc);
  - CQL/BCQL parsing through `BLQueryParser` (or `CorpusQueryLanguageParser` if it is kept);
  - `DocumentFormats` and `Indexer.create` checked against 5.0.
- **Remove `liftArcTargetPosConstraint` and its POS post-filter** if the target-constraint test passes on 5.0. If it still fails, keep the workaround behind one documented method and say so in its Javadoc.
- **Format configs:** keep `conllu-deps.blf.yaml` as the only active format. Retire `conllu-sentences`/`conllu-integrated` (WPL/tabular, no arcs), together with `scripts/conllu_to_wpl.py` and the legacy code path in `Main`, unless a test still needs them.
- **Clean code:**
  - one place for BCQL string building (`RelationUtils`);
  - no dead fallbacks (the `IllegalArgumentException` → full-hit-text fallback goes if 5.0 grouping works);
  - Javadoc updated.
  - `CLAUDE.md` is corrected: it now wrongly says Lucene 10.3.2 and lists stale endpoints. `docs/BLACKLAB_API_NOTES.md` is rewritten for 5.0.
- **Index compatibility:**
  - open `fpsyg_index_deps` (a copy, read-only) with 5.0 in a manual check;
  - if it opens, the server can switch to it at once for dependency queries;
  - if not, the Phase 2 re-index replaces it anyway.

### 1c. Verify

- `mvn clean test`: all green; no `@Disabled` without a reason in its message.
- `mvn package`, then start the server on the fixture index and run:
  - `curl POST /api/bcql` with an arc query;
  - `GET /api/sketch/model/dep/nsubj`.
- Run `/code-review` (or the simplify pass) on the diff before merging to main.

## Phase 2: re-index with articles as documents, metadata and sections

### 2a. Converter, test-driven

- **Language.** Python script `scripts/build_article_conllu.py`, run with `-I`, plus tests in `scripts/test_build_article_conllu.py`. Alternative: a Java `ArticleConlluBuilder` in `indexer/`. Default to Java, to keep the repo single-language for indexing, with JUnit tests on a tiny fixture.
- **Input:**
  - stream `fpsyg_filtered_tagged.conllu`;
  - split at "Journal Information" (handle CRLF);
  - read the `DOI:` line;
  - look up `fpsyg-VV-NNNNN.xml` by DOI;
  - report articles without XML, or XML without articles (expected: 1).
- **Metadata from the XML:**
  - `doi`, `year` (epub), `category` (the `<subject>` under heading), `specialty` (regex on the fn text "submitted to … a (specialty|section)"), `title`, and `article-type`;
  - normalize the specialty spellings: "Organisational/Organizational", "Gender, Sex and Sexuality/Sexualities", the typos.
- **Sections:**
  - a sentence whose normalized text equals an XML `<sec><title>` opens a section;
  - section type comes from `sec-type` if present, else from a title map (intro, methods, results, discussion, conclusion, other);
  - back matter: acknowledgments, conflict of interest, funding, author contributions, references, supplementary material.
- **Boilerplate:**
  - drop the header block, from "Journal Information" up to the title;
  - drop the `[corresp]`/`[other]` lines, license sentences, and the References section;
  - keep the other back-matter sections but tag them `backmatter`, so queries can exclude them;
  - this replaces the prefix lists in `filter_conllu_boilerplate.py`.
- **Output:** one CoNLL-U file per article, in a form BlackLab 5.0's CoNLL-U reader turns into document metadata and spans.
  - **Spike first, on the fixture from 1a:** does the native reader take `# newdoc id`/comment metadata and inline spans?
  - If not, use `containerPath: doc(...)` external metadata (a per-article JSON sidecar via `$inputFilePath`, a 5.0 feature) for document metadata.
  - For sections, use either the 5.0 `inlineTags` support or a `section` token annotation (type per token; queryable as `[section="intro"]`).
  - Choose the simplest option that passes the 1a metadata and section tests.
- **Forward index:** add forward indexes for `head` and `wordnum` in `conllu-deps.blf.yaml`. Term spans need them in Phase 3.

### 2b. Re-index and switch

- Index all 21,083 articles with 5.0 into `D:\corpora_philsci\fpsyg_index_bl5`. Run it in the background and log the time.
- Keep `fpsyg_index` and `fpsyg_index_deps` until the server has been switched and checked.
- **Checks:**
  - the document count equals the number of matched articles;
  - sentence and token totals stay within a small tolerance of the old index, minus the dropped boilerplate;
  - metadata grouping by `specialty` reproduces the counts already measured (Cognition 2,289, …);
  - spot-check 20 section assignments against the XML.

## Phase 3: terminology extraction in ConceptSketch (Java)

New package `terminology/`, test-driven with the fixture:

- **`TermFrameConfig`:** frames as BCQL in `grammars/term_frames.json`. The frames are `as` (functional verb `-obl->` NP with `-case-> "as"`), `appos`, `poss` (`-nmod:poss->` PROPN), `by` (`-acl->` attribution verb `-obl->` PROPN with "by"), `this` (demonstrative subject) and `than`. Each frame also carries a target row hint; the pilot showed that `as` mostly yields link vocabulary.
- **`TermSpanBuilder`:** builds the NP around the frame's head token from `head`/`wordnum` and the `compound`/`amod` children, using the **surface form, lowercased**. The lemma is used only for the head. This fixes "compete accumulator model".
- **`CValueScorer`:** a pure function. It covers nested C-value with sub-phrase emission, length strata (1, 2, 3+), a minimum document frequency, and reciprocal-rank fusion for one combined list. Unit tests use hand-computed values.
- **`DispersionScorer`:** rate-normalized entropy over `specialty` (hits per million tokens per section, from BlackLab document grouping); also over `category` and `section` type.
- **Boilerplate exclusion:** by default `within` non-backmatter sections.
- **API and CLI:**
  - `GET /api/terms?frames=as,poss&stratum=2&minDocs=3&top=200` returns term, f, docs, C-value, dispersion, frame counts and 3 examples;
  - CLI `terms --index … --out terms.tsv` for batch runs;
  - optionally a webapp tab later.
- **Check:** reproduce the Python pilot's top lists on the same subset (the first 1,599 articles) within the expected differences (boilerplate gone, surface-form spans). Report the runtime on the full corpus.

## Phase 4: sense classification (Python toolkit)

In `D:\git\taxonomy-modeling-toolkit\scripts\artifact_terms\`, with test files following the repo's convention:

- **Export:** the top N candidates per stratum and frame from `/api/terms`, with up to 20 occurrences each (sentence + span + metadata).
- **GLiNER2:**
  - zero-shot on the existing setup (batch 64, fp16), with a new label-description JSON;
  - classes: theoretical artifact (kind term / named artifact), statistical model or test, animal or biological model, task or paradigm, apparatus or software, phenomenon or capacity, measurement indicator, metadiscourse;
  - per-term smoothed purity, and a bifurcated profile for terms like *model*, *map* and *network*.
- **Local Qwen (OpenAI API on localhost:8000):**
  - "gloss first, then classify" (from the contrastive-delimitation proposal), for low-confidence GLiNER2 cases and occurrences where GLiNER2 and the frame disagree;
  - the response is logged with the prompt version;
  - Qwen is not used for final codings without a check.
- **Validation:**
  - 200 occurrences, stratified by frequency band and frame, hand-coded by the assistant and labelled as such, plus a spot-check by the author;
  - report per-class precision/recall for GLiNER2 and Qwen, and Gwet's AC1 for coder vs model.
- **Recall check:** against the 213-artifact names (named artifacts) and the atlas kind-term list. This replaces the proposals' expert gold lexicon.

## Order and gates

1. Phase 0 → 1a → 1b → 1c. Gate: all tests green on 5.0, review clean.
2. Phase 2a spike decides the metadata/section mechanism → 2a → 2b. Gate: count checks pass.
3. Phase 3. Gate: pilot reproduction.
4. Phase 4.

## Decisions taken by default (say if you disagree)

- The work in progress is committed on its own branch before anything changes.
- The converter is written in Java (one language for indexing).
- References are dropped from the index; other back matter is tagged, not dropped.
- 5.0.0 from Central, unless 5.0.1 resolves cleanly.
