# BlackLab 5.0 API Notes

Facts about the BlackLab 5.0.0 API as used by this project (see
`BlackLabQueryExecutor`, `CollocateQueryHelper`, `BlackLabConllUIndexer`).
BlackLab 5.0.0 and Lucene 9.11.1 come from Maven Central.

## Packages and classes in use

| Package | Classes |
|---|---|
| `nl.inl.blacklab.search` | `BlackLab` (`open`, `openForWriting`), `BlackLabIndex`, `BlackLabIndexWriter`, `Concordance`, `ConcordanceType`, `TermFrequencyList` |
| `nl.inl.blacklab.search.results.hitresults` | `HitResults`, `HitGroups`, `HitGroup`, `HitGroupScorer`, `Concordances`, `ContextSize` |
| `nl.inl.blacklab.search.results.hits` | `Hits`, `Hit` |
| `nl.inl.blacklab.search.results` | `Results` (`NO_LIMIT`) |
| `nl.inl.blacklab.search.textpattern` | `TextPattern`, `CompleteQuery` |
| `nl.inl.blacklab.search.lucene` | `BLSpanQuery`, `RelationInfo` |
| `nl.inl.blacklab.resultproperty` | `HitProperty`, `HitPropertyCaptureGroup`, `HitPropertyHitText`, `HitPropertyMultiple`, `PropertyValue` |
| `nl.inl.blacklab.searches` | `SearchHits` |
| `nl.inl.blacklab.queryParser.corpusql` | `BcqlQueryLanguageParser` |
| `nl.inl.blacklab.index` | `Indexer`, `IndexListener`, `IndexSource`, `IndexSourceTypeFile`, `DocumentFormats` |

## Parsing and running queries

BCQL is parsed with `BcqlQueryLanguageParser.parseQuery(String)` (throws `InvalidQuery`).
The project always goes through `CollocateQueryHelper.parse`, which first rewrites the
grammar labels `1:` / `2:` to `head:` / `coll:` (`BcqlLabels.toBlackLab`), because BCQL
capture names must start with a letter.

Two ways of running a pattern:

```java
// Paged hits (BCQL endpoint): compile against the main annotated field, then window.
BLSpanQuery query = pattern.toQuery(index, index.mainAnnotatedField().name());
HitResults hitResults = index.find(query);
Hits window = hitResults.window(first, size).getHits();   // first = 0-based offset

// Grouped counts (collocate statistics): group on capture groups.
SearchHits hits = index.search().find(new CompleteQuery(pattern));
HitGroups groups = hits.groupStats(groupBy, Results.NO_LIMIT, HitGroupScorer.NONE).execute();
// groupWithStoredHits(...) instead of groupStats(...) when the hits are needed afterwards
```

`toQuery(index, field)` takes the field name, not the field object.

## Capture-group grouping for collocates

The collocate lemma (and xpos) is read from the `coll` capture, not from the hit text:

```java
new HitPropertyCaptureGroup(index, lemmaAnnotation, MatchSensitivity.INSENSITIVE,
        BcqlLabels.COLLOCATE, RelationInfo.SpanMode.FULL_SPAN);
```

Several properties are combined with `HitPropertyMultiple`. For a page of hits,
`prop.copyWith(window)` binds the property to those hits and `prop.get(i)` gives the value
for hit `i`.

Relation (dependency) queries: a relation hit spans the **source token only** (the arc
head). The target token is reachable only through a capture, so the collocate must always
be taken from the `coll` capture with `SpanMode.FULL_SPAN`; reading the hit text would
return the headword.

## Concordances

```java
Concordances c = window.concordances(
        ContextSize.get(60, 60, Integer.MAX_VALUE), ConcordanceType.FORWARD_INDEX);
String[] parts = c.get(hit).parts();   // [left XML, match XML, right XML]
```

Always use the three-argument `ContextSize.get(before, after, maxSnippetLength)`; the
two-argument form is `(size, maxSnippetLength)` and clips the whole snippet.

Each part is XML with `<w lemma=".." xpos=".." ...>` tokens. Sentences are `<s>` spans
(from the `conllu-deps` format), so a concordance is trimmed to one sentence by keeping text
after the last `<s>` in the left part and before the first `</s>` in the right part
(`BlackLabSnippetParser.trimLeftXmlAtSentence` / `trimRightXmlAtSentence`).

## Indexing

```java
DocumentFormats.addConfigFormatsInDirectories(List.of(new File(formatDir)));
BlackLabIndexWriter writer = BlackLab.openForWriting(indexDir, true, formatName);
Indexer indexer = Indexer.create(writer, formatName);
IndexSource source = new IndexSourceTypeFile().get(path, PluginParams.NONE);
source.setFileIteratorSettings(new FileIterator.FileIteratorSettings(true, false, glob));
indexer.index(source, FileConverter.ExtraConverters.NONE);
indexer.close();   // commits segments and writes index metadata
```

- The format is `conllu-deps.blf.yaml` (BlackLab's native `conll-u` reader): HEAD/DEPREL
  become dependency relations, sentences become `<s>` spans.
- `FileIteratorSettings(recurse, processArchives, glob)`: a directory is indexed with
  glob `*.conllu`, a single file with `*`. One file is one BlackLab document, so large
  corpora are split first (`ConlluConverter.splitConlluChunks`).
- `IndexListener.tokensDone` and `fileDone` give the token and document counts; counts are
  final only after `close()`.

## Shaded jar

BlackLab's Lucene 9.11.1 ships its Java 21 MMap provider under `META-INF/versions/`. The
shaded jar therefore needs `Multi-Release: true` in its manifest (configured in `pom.xml`
via the shade plugin's `ManifestResourceTransformer`); without it the provider is not found
