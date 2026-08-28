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

import lombok.extern.slf4j.Slf4j;
import org.eclipse.rdf4j.model.IRI;
import org.eclipse.rdf4j.model.Value;
import org.eclipse.rdf4j.model.vocabulary.RDF;
import org.eclipse.rdf4j.query.QueryLanguage;
import org.eclipse.rdf4j.query.algebra.StatementPattern;
import org.eclipse.rdf4j.query.algebra.Var;
import org.eclipse.rdf4j.query.algebra.helpers.AbstractQueryModelVisitor;
import org.eclipse.rdf4j.query.parser.ParsedOperation;
import org.eclipse.rdf4j.query.parser.ParsedQuery;
import org.eclipse.rdf4j.query.parser.ParsedUpdate;
import org.eclipse.rdf4j.query.parser.QueryParserUtil;
import org.springframework.stereotype.Service;

import java.util.LinkedHashSet;
import java.util.Set;

import static java.lang.String.format;

/**
 * Reads a SPARQL query and reports the vocabulary it commits to: the properties
 * it traverses and the classes it asks for by name.
 *
 * <p>This is what makes station selection a property of the query rather than of
 * a label somebody attached to it. A station publishes the classes and
 * properties its dataset contains; a query that never mentions any of them has
 * nothing to find there.
 *
 * <p>Only <em>constants</em> count. A pattern like {@code ?s ?p ?o} names no
 * vocabulary, and treating it as a match for everything would make every query
 * relevant everywhere — so an unbound term contributes nothing rather than
 * matching freely. The traversal reuses RDF4J's algebra visitor, the same
 * mechanism the station's {@code QueryPolicyService} uses to find SERVICE
 * clauses, which means {@code OPTIONAL}, {@code UNION}, {@code MINUS},
 * subselects and property paths are all walked without special cases: the parser
 * has already expanded them into statement patterns.
 */
@Slf4j
@Service
public class SparqlTermExtractor {

    /**
     * Extracts the referenced vocabulary, or {@link QueryTerms#empty()} if the
     * query cannot be parsed. An unparseable payload is not an error here: this
     * service only decides where to *offer* a query, and the station remains the
     * authority on whether to run it.
     */
    public QueryTerms extract(String query) {
        if (query == null || query.isBlank()) {
            return QueryTerms.empty();
        }
        final ParsedOperation operation;
        try {
            operation = QueryParserUtil.parseOperation(QueryLanguage.SPARQL, query, null);
        }
        catch (Exception exception) {
            log.warn(format("Could not parse payload for term extraction: %s",
                    exception.getMessage()));
            return QueryTerms.empty();
        }

        final Set<String> classes = new LinkedHashSet<>();
        final Set<String> properties = new LinkedHashSet<>();
        final AbstractQueryModelVisitor<RuntimeException> visitor =
                new AbstractQueryModelVisitor<>() {
                    @Override
                    public void meet(StatementPattern node) {
                        collect(node, classes, properties);
                        super.meet(node);
                    }
                };

        if (operation instanceof ParsedQuery parsedQuery) {
            parsedQuery.getTupleExpr().visit(visitor);
        }
        else if (operation instanceof ParsedUpdate parsedUpdate) {
            // Present for completeness: a station's policy refuses updates, but a
            // train carrying one still describes the vocabulary it would touch.
            parsedUpdate.getUpdateExprs().forEach(expr -> expr.visit(visitor));
        }
        return new QueryTerms(Set.copyOf(classes), Set.copyOf(properties));
    }

    private void collect(
            StatementPattern node, Set<String> classes, Set<String> properties
    ) {
        final IRI predicate = constantIri(node.getPredicateVar());
        if (predicate == null) {
            return;
        }
        if (RDF.TYPE.equals(predicate)) {
            // "?s a ex:Thing" names a class; "?s a ?type" names nothing.
            final IRI type = constantIri(node.getObjectVar());
            if (type != null) {
                classes.add(type.stringValue());
            }
            return;
        }
        properties.add(predicate.stringValue());
    }

    /**
     * The IRI a pattern position is pinned to, or null when it is a variable.
     * RDF4J models constants as anonymous vars carrying a value, so "has a
     * value" rather than "is not anonymous" is the test that matters.
     */
    private IRI constantIri(Var position) {
        if (position == null) {
            return null;
        }
        final Value value = position.getValue();
        return value instanceof IRI iri ? iri : null;
    }

    /**
     * The vocabulary a query references. Classes and properties are kept apart
     * because they are matched against different VoID partitions.
     */
    public record QueryTerms(Set<String> classes, Set<String> properties) {

        public static QueryTerms empty() {
            return new QueryTerms(Set.of(), Set.of());
        }

        public boolean isEmpty() {
            return classes.isEmpty() && properties.isEmpty();
        }

        public Set<String> all() {
            final Set<String> merged = new LinkedHashSet<>(classes);
            merged.addAll(properties);
            return merged;
        }
    }
}
