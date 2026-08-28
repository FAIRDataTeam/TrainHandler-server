--
-- The MIT License
-- Copyright © 2022 FAIR Data Team
--
-- Permission is hereby granted, free of charge, to any person obtaining a copy
-- of this software and associated documentation files (the "Software"), to deal
-- in the Software without restriction, including without limitation the rights
-- to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
-- copies of the Software, and to permit persons to whom the Software is
-- furnished to do so, subject to the following conditions:
--
-- The above copyright notice and this permission notice shall be included in
-- all copies or substantial portions of the Software.
--
-- THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
-- IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
-- FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
-- AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
-- LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
-- OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
-- THE SOFTWARE.
--

-- Content-based station discovery.
--
-- Lets the handler answer "which stations can answer this query?" from published
-- metadata instead of being told the answer by the caller. A station declares
-- the classes and properties its dataset contains (VoID); a train's SPARQL
-- payload references some set of terms; the overlap decides where it goes.
--
-- Terms are stored newline-separated rather than in a child table, matching how
-- station.keywords already holds a comma-joined list. Newline, not comma,
-- because a comma is legal inside an IRI. Scoring needs every station's term set
-- at once anyway (a term shared by all stations is not discriminating), so there
-- is nothing for a join to save here.

-- What each dataset contains, harvested from its void:Dataset description.
ALTER TABLE station ADD COLUMN vocabulary_classes TEXT;
ALTER TABLE station ADD COLUMN vocabulary_properties TEXT;

-- What each train's payload asks for, resolved and parsed at index time so
-- discovery is a local decision and does not refetch on every request.
ALTER TABLE train ADD COLUMN query_text TEXT;
ALTER TABLE train ADD COLUMN query_classes TEXT;
ALTER TABLE train ADD COLUMN query_properties TEXT;

-- Why a target was selected. Null for targets the caller chose explicitly,
-- which is what distinguishes a resolved plan from a hand-addressed one.
ALTER TABLE plan_target ADD COLUMN match_score DOUBLE PRECISION;
ALTER TABLE plan_target ADD COLUMN matched_terms TEXT;
