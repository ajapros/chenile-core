Feature: Polymorphic operations
  An operation is polymorphic when its payload type depends on the request. chenile-core lists the variants of
  such an operation once at startup, from its body type selector or an explicit provider, and resolves the variant
  of each request in the typing step of the chenile-highway.

  Scenario: Every operation has a contract name and a description
    Then operation "plain" of service "polymorphService" has contract name "plainFetch"
    And operation "plain" of service "polymorphService" has description "Fetch a plain value"
    And operation "unnamed" of service "polymorphService" has contract name "polymorphService_unnamed"
    And operation "unnamed" of service "polymorphService" has description "Polymorphism test service"
    And operation "unnamed" of service "polymorphService" has variants ""

  Scenario: A body type selector that lists its variants makes the operation polymorphic
    Then operation "ticket" of service "polymorphService" has variants "polymorphService_ticket_open,polymorphService_ticket_close"
    And variant "polymorphService_ticket_open" of operation "ticket" of service "polymorphService" has description "open a ticket"
    And variant "polymorphService_ticket_open" of operation "ticket" of service "polymorphService" needs authorities "ticket.open"

  Scenario: Registered subclasses become variants selected by a body field
    Then operation "shape" of service "polymorphService" has variants "polymorphService_shape_circle,polymorphService_shape_square"
    And variant "polymorphService_shape_circle" of operation "shape" of service "polymorphService" is selected by body field "type" = "circle"
    And variant "polymorphService_shape_circle" of operation "shape" of service "polymorphService" has description "Polymorphism test service"

  Scenario: A request is typed and its variant resolved from a path variable
    When I PATCH a REST request to URL "/polymorph/ticket/t1/open" with payload
    """
    {"comment": "please look", "priority": "high"}
    """
    Then success is true
    And the REST response key "bodyType" is "OpenTicketPayload"
    And the REST response key "variant" is "polymorphService_ticket_open"

  Scenario: When the selector sets no type, the default body type is used
    When I PATCH a REST request to URL "/polymorph/ticket/t1/note" with payload
    """
    {"comment": "just a note"}
    """
    Then success is true
    And the REST response key "bodyType" is "TicketPayload"
    And the REST response key "variant" is "none"

  Scenario: A request is typed and its variant resolved from a body field
    When I POST a REST request to URL "/polymorph/shape" with payload
    """
    {"type": "circle", "radius": 2.0}
    """
    Then success is true
    And the REST response key "bodyType" is "Circle"
    And the REST response key "variant" is "polymorphService_shape_circle"
