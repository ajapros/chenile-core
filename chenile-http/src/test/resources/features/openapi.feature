Feature: Chenile contracts in the OpenAPI document
  Every Chenile HTTP operation is published with its contract name and description, and polymorphic operations
  publish their variants: one path per variant selected by a path variable, and a oneOf body for variants selected
  by a body field.

  Background:
    When I read the OpenAPI document

  Scenario: An operation is named and described by its contract
    Then the OpenAPI operation "GET" "/polymorph/plain/{id}" has id "plainFetch"
    And the OpenAPI operation "GET" "/polymorph/plain/{id}" has summary "Fetch a plain value"
    And the OpenAPI operation "GET" "/polymorph/unnamed/{id}" has id "polymorphService_unnamed"

  Scenario: A variant selected by a path variable gets its own path
    Then the OpenAPI operation "PATCH" "/polymorph/ticket/{id}/open" has id "polymorphService_ticket_open"
    And the OpenAPI operation "PATCH" "/polymorph/ticket/{id}/open" has summary "open a ticket"
    And the OpenAPI operation "PATCH" "/polymorph/ticket/{id}/open" needs authorities "ticket.open"
    And the OpenAPI operation "PATCH" "/polymorph/ticket/{id}/close" has id "polymorphService_ticket_close"
    And the OpenAPI operation "PATCH" "/polymorph/ticket/{id}/{eventId}" has id "polymorphService_ticket"

  Scenario: Variants selected by a body field form a discriminated oneOf body
    Then the OpenAPI operation "POST" "/polymorph/shape" takes one of 2 bodies discriminated by "type"
