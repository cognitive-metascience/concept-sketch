# dep-corpus fixture

Two articles from Frontiers in Psychology (CC BY 4.0), tagged with Stanza and converted by
`build-articles`, copied unchanged from the production corpus:

- fpsyg-11-00011: Cyber Security: Effects of Penalizing Defenders in Cyber-Security Games via
  Experimentation and Computational Modeling. doi:10.3389/fpsyg.2020.00011
- fpsyg-11-00012: Psychometric Properties of the Chinese Version of Anxiety Sensitivity Index-3
  in Women Diagnosed With Breast Cancer. doi:10.3389/fpsyg.2020.00012

About 13 300 tokens of real parser output, with copulas and sentences up to 180 tokens long.
Used to check that the single-pass dependency sketch gives the same collocates as the
per-relation BlackLab queries.
