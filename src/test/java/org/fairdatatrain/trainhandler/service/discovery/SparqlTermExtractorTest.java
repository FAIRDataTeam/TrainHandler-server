/**
 * The MIT License
 * Copyright © 2022 FAIR Data Team
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */
package org.fairdatatrain.trainhandler.service.discovery;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SparqlTermExtractorTest {

    private static final String SIO = "http://semanticscience.org/resource/";

    private final SparqlTermExtractor extractor = new SparqlTermExtractor();

    @Test
    @DisplayName("constant predicates are collected, and rdf:type objects become classes")
    void collectsPredicatesAndTypes() {
        final SparqlTermExtractor.QueryTerms terms = extractor.extract("""
                PREFIX sio: <http://semanticscience.org/resource/>
                SELECT ?analyte WHERE {
                  ?process sio:SIO_000229 ?value ; sio:SIO_000291 ?trait .
                  ?trait a sio:SIO_010043 ; sio:SIO_000300 ?analyte .
                }
                """);
        assertEquals(java.util.Set.of(SIO + "SIO_010043"), terms.classes());
        assertEquals(
                java.util.Set.of(SIO + "SIO_000229", SIO + "SIO_000291", SIO + "SIO_000300"),
                terms.properties());
    }

    @Test
    @DisplayName("an unbound pattern names no vocabulary, so it matches nothing")
    void ignoresVariablePredicates() {
        // The important negative: if "?s ?p ?o" contributed a wildcard, every
        // query would be relevant at every station and discovery would be moot.
        final SparqlTermExtractor.QueryTerms terms =
                extractor.extract("SELECT * WHERE { ?s ?p ?o }");
        assertTrue(terms.isEmpty());
    }

    @Test
    @DisplayName("a variable class is not collected")
    void ignoresVariableTypes() {
        final SparqlTermExtractor.QueryTerms terms =
                extractor.extract("SELECT ?t WHERE { ?s a ?t }");
        assertTrue(terms.classes().isEmpty());
        // rdf:type itself is structural and deliberately not reported as a
        // property: it is how classes are named, not a property of the data.
        assertTrue(terms.properties().isEmpty());
    }

    @Test
    @DisplayName("OPTIONAL, UNION and MINUS branches are all walked")
    void walksAllBranches() {
        final SparqlTermExtractor.QueryTerms terms = extractor.extract("""
                PREFIX ex: <http://example.org/>
                SELECT * WHERE {
                  ?s ex:a ?x .
                  OPTIONAL { ?s ex:b ?y }
                  { ?s ex:c ?z } UNION { ?s ex:d ?w }
                  MINUS { ?s ex:e ?v }
                }
                """);
        assertEquals(
                java.util.Set.of("http://example.org/a", "http://example.org/b",
                        "http://example.org/c", "http://example.org/d",
                        "http://example.org/e"),
                terms.properties());
    }

    @Test
    @DisplayName("a subselect contributes its vocabulary too")
    void walksSubselects() {
        final SparqlTermExtractor.QueryTerms terms = extractor.extract("""
                PREFIX ex: <http://example.org/>
                SELECT * WHERE {
                  ?s ex:outer ?o .
                  { SELECT ?s WHERE { ?s ex:inner ?i } }
                }
                """);
        assertTrue(terms.properties().contains("http://example.org/outer"));
        assertTrue(terms.properties().contains("http://example.org/inner"));
    }

    @Test
    @DisplayName("a property path contributes the predicates it names")
    void walksPropertyPaths() {
        final SparqlTermExtractor.QueryTerms terms = extractor.extract("""
                PREFIX ex: <http://example.org/>
                SELECT * WHERE { ?s ex:a/ex:b ?o }
                """);
        assertTrue(terms.properties().contains("http://example.org/a"));
        assertTrue(terms.properties().contains("http://example.org/b"));
    }

    @Test
    @DisplayName("an ASK query is handled like any other")
    void handlesAsk() {
        final SparqlTermExtractor.QueryTerms terms = extractor.extract("""
                PREFIX ex: <http://example.org/>
                ASK { ?s ex:a ?o }
                """);
        assertTrue(terms.properties().contains("http://example.org/a"));
    }

    @Test
    @DisplayName("an unparseable or empty payload yields nothing rather than throwing")
    void toleratesGarbage() {
        assertTrue(extractor.extract("this is not sparql").isEmpty());
        assertTrue(extractor.extract("").isEmpty());
        assertTrue(extractor.extract(null).isEmpty());
    }

    @Test
    @DisplayName("the BEAT-COVID cytokine train and ward train share no vocabulary")
    void theTwoDemoTrainsAreDisjoint() {
        // This is the property the routing demonstration depends on.
        final SparqlTermExtractor.QueryTerms cytokine = extractor.extract("""
                PREFIX sio: <http://semanticscience.org/resource/>
                SELECT ?analyte (AVG(?value) AS ?mean) WHERE {
                  ?process sio:SIO_000229 ?valueNode ;
                           sio:SIO_000230 ?bs ;
                           sio:SIO_000291 ?trait .
                  ?trait a sio:SIO_010043 ; sio:SIO_000300 ?analyte .
                  ?valueNode sio:SIO_000300 ?value .
                } GROUP BY ?analyte
                """);
        final SparqlTermExtractor.QueryTerms ward = extractor.extract("""
                PREFIX obo:  <http://purl.obolibrary.org/obo/>
                PREFIX rdfs: <http://www.w3.org/2000/01/rdf-schema#>
                SELECT ?ward (COUNT(DISTINCT ?role) AS ?n) WHERE {
                  ?role obo:RO_0001025 ?wardNode .
                  ?wardNode a obo:NCIT_C21541 ; rdfs:label ?ward .
                } GROUP BY ?ward
                """);

        assertTrue(cytokine.classes().contains(SIO + "SIO_010043"));
        assertTrue(ward.classes().contains("http://purl.obolibrary.org/obo/NCIT_C21541"));

        // No shared class, and the only shared property is the generic
        // "has value" -- which is exactly why the matcher discounts terms every
        // station declares.
        assertTrue(java.util.Collections.disjoint(cytokine.classes(), ward.classes()));
        final var sharedProperties = new java.util.HashSet<>(cytokine.properties());
        sharedProperties.retainAll(ward.properties());
        assertFalse(sharedProperties.contains("http://purl.obolibrary.org/obo/RO_0001025"));
    }
}
