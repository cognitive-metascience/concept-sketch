# mini-corpus fixture

Hand-annotated CoNLL-U fixture (UD v2 English / EWT conventions, Penn XPOS) for tests.
Files: doc1.conllu (theoretical, 5 sentences), doc2.conllu (empirical, 4), doc3.conllu (backmatter-like, 3).
Line endings are CRLF. MISC and FEATS are "_" throughout. Passive subjects use `nsubj:pass`
(so they are NOT counted under `nsubj`); "rather than" is `cc` (rather, on the conjunct) + `fixed` (than, on rather).

Everything below was produced by running a plain-Python parser over the three files
(no conllu/udapi packages). Counts are exact and may be asserted by tests.

## Parser output

```
a) tokens / sentences
  doc1: sentences=5 tokens=55
  doc2: sentences=4 tokens=31
  doc3: sentences=3 tokens=22
  TOTAL: sentences=12 tokens=108

b) lemma counts (per doc / total)
  model: doc1=2 doc2=1 doc3=0 total=3
  framework: doc1=2 doc2=0 doc3=0 total=2
  theory: doc1=1 doc2=0 doc3=1 total=2

c) DEPREL counts overall
  deprel            count
  det               18
  punct             15
  root              12
  nsubj             10
  case              9
  compound          6
  obj               5
  obl               4
  amod              3
  aux:pass          3
  nmod              3
  nsubj:pass        3
  advmod            2
  appos             2
  cc                2
  conj              2
  cop               2
  acl               1
  acl:relcl         1
  ccomp             1
  fixed             1
  mark              1
  nmod:poss         1
  obl:agent         1
  (sum=108)

d) arcs (doc, sent_id, head lemma, deprel, dependent lemma, dependent XPOS)
  [nsubj]
    doc1-s1: (serve, nsubj, model, NN)
    doc1-s2: (unify, nsubj, that, WDT)
    doc1-s3: (incomplete, nsubj, sketch, NN)
    doc1-s4: (predict, nsubj, framework, NN)
    doc1-s5: (treat, nsubj, we, PRP)
    doc2-s2: (serve, nsubj, time, NN)
    doc2-s3: (complete, nsubj, participant, NNS)
    doc2-s4: (explain, nsubj, model, NN)
    doc3-s2: (declare, nsubj, author, NNS)
    doc3-s3: (correct, nsubj, theory, NN)
    count=10
  [obl]
    doc1-s1: (serve, obl, heuristic, NN)
    doc1-s5: (treat, obl, tool, NN)
    doc2-s2: (serve, obl, index, NN)
    doc3-s2: (conduct, obl, absence, NN)
    count=4
  [obl:agent]
    doc2-s1: (propose, obl:agent, Chun, NNP)
    count=1
  [appos]
    doc1-s2: (coding, appos, framework, NN)
    doc1-s3: (Craver, appos, 2007, CD)
    count=2
  [nmod:poss]
    doc1-s3: (sketch, nmod:poss, Craver, NNP)
    count=1
  [case]
    doc1-s1: (heuristic, case, as, IN)
    doc1-s1: (making, case, for, IN)
    doc1-s3: (Craver, case, 's, POS)
    doc1-s5: (tool, case, as, IN)
    doc2-s1: (Chun, case, by, IN)
    doc2-s2: (index, case, as, IN)
    doc2-s2: (speed, case, of, IN)
    doc3-s2: (absence, case, in, IN)
    doc3-s2: (relationship, case, of, IN)
    count=9
  [det]
    doc1-s1: (model, det, the, DT)
    doc1-s1: (heuristic, det, a, DT)
    doc1-s2: (framework, det, a, DT)
    doc1-s4: (framework, det, this, DT)
    doc1-s5: (model, det, the, DT)
    doc1-s5: (tool, det, a, DT)
    doc1-s5: (theory, det, a, DT)
    doc2-s1: (taxonomy, det, the, DT)
    doc2-s2: (index, det, a, DT)
    doc2-s3: (participant, det, the, DT)
    doc2-s3: (task, det, the, DT)
    doc2-s4: (model, det, this, DT)
    doc2-s4: (data, det, the, DT)
    doc3-s2: (author, det, the, DT)
    doc3-s2: (research, det, the, DT)
    doc3-s2: (absence, det, the, DT)
    doc3-s2: (relationship, det, any, DT)
    doc3-s3: (theory, det, the, DT)
    count=18
  [amod]
    doc1-s2: (coding, amod, predictive, JJ)
    doc1-s4: (response, amod, fast, JJR)
    doc3-s2: (relationship, amod, commercial, JJ)
    count=3
  [compound]
    doc1-s1: (diffusion, compound, drift, NN)
    doc1-s1: (model, compound, diffusion, NN)
    doc1-s1: (making, compound, decision, NN)
    doc1-s3: (sketch, compound, mechanism, NN)
    doc2-s2: (time, compound, reaction, NN)
    doc2-s2: (speed, compound, processing, NN)
    count=6

e) obl arcs with head lemma 'serve' and dependent XPOS NN: 2

f) sentences whose root has UPOS VERB: 9 of 12
   doc1: 4 of 5
   doc2: 4 of 4
   doc3: 1 of 3

Validation: OK (10 tab-separated columns, contiguous IDs, one root per sentence, valid HEADs, no cycles, PUNCT->punct, tokens match # text, CRLF line endings)
```
