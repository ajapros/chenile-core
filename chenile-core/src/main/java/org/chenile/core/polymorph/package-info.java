/**
 * Polymorphic contracts: an operation whose payload type, authorities, name and description vary per
 * request. A {@link org.chenile.core.polymorph.ChenilePolymorphProvider} lists the
 * {@link org.chenile.core.polymorph.ChenilePolymorphVariant}s of an operation once, at startup; MCP, OpenAPI and
 * the service registry publish them, and the chenile-highway resolves the variant of each request.
 * See ADR 0001 (polymorphic contracts) in chenile-core/docs/adr.
 */
package org.chenile.core.polymorph;
