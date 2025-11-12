package fr.digitech.content.admin.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import fr.digitech.content.persistence.entity.metadata.Cardinality;
import fr.digitech.content.persistence.entity.metadata.EntityType;
import fr.digitech.content.persistence.entity.metadata.PropertyType;
import fr.digitech.content.persistence.entity.metadata.PropertyTypeType;
import fr.digitech.content.persistence.repository.metadata.EntityTypeRepository;
import jakarta.persistence.EntityNotFoundException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class JsonSchemaGeneratorService {

  // JSON Schema Keywords
  private static final String SCHEMA_KEY = "$schema";
  private static final String REF_KEY = "$ref";
  private static final String TITLE_KEY = "title";
  private static final String TYPE_KEY = "type";
  private static final String DESCRIPTION_KEY = "description";
  private static final String FORMAT_KEY = "format";
  private static final String PROPERTIES_KEY = "properties";
  private static final String REQUIRED_KEY = "required";
  private static final String ITEMS_KEY = "items";
  private static final String ONE_OF_KEY = "oneOf";

  // JSON Schema Types
  private static final String TYPE_OBJECT = "object";
  private static final String TYPE_ARRAY = "array";
  private static final String TYPE_STRING = "string";
  private static final String TYPE_INTEGER = "integer";
  private static final String TYPE_NUMBER = "number";
  private static final String TYPE_BOOLEAN = "boolean";

  // JSON Schema Formats
  private static final String FORMAT_DATE_TIME = "date-time";

  // JSON Schema URIs
  private static final String SCHEMA_DRAFT_07_URI = "http://json-schema.org/draft-07/schema#";
  private static final String DEFINITIONS_PREFIX = "#/definitions/";

  // Standard Property Names
  private static final String PROP_ID = "id";
  private static final String PROP_NAME = "name";
  private static final String PROP_DESCRIPTION = "description";
  private static final String PROP_CREATED_DATE = "createdDate";
  private static final String PROP_LAST_MODIFIED_DATE = "lastModifiedDate";
  private static final String PROP_CHILDREN = "children";

  // Message keys for descriptions
  private static final String MSG_KEY_ENTITY_ID = "json.schema.description.entity.id";
  private static final String MSG_KEY_UNIQUE_ID = "json.schema.description.unique.id";
  private static final String MSG_KEY_ENTITY_NAME = "json.schema.description.entity.name";
  private static final String MSG_KEY_ENTITY_DESCRIPTION = "json.schema.description.entity.description";
  private static final String MSG_KEY_CREATION_DATE = "json.schema.description.creation.date";
  private static final String MSG_KEY_LAST_MODIFICATION_DATE = "json.schema.description.last.modification.date";
  private static final String MSG_KEY_CHILD_ENTITIES = "json.schema.description.child.entities";

  private final EntityTypeRepository entityTypeRepository;
  private final ObjectMapper         objectMapper;
  private final MessageSource        messageSource;

  /**
   * Generate JSON Schema for an EntityType including its children
   *
   * @param entityTypeId The ID of the EntityType
   * @return JSON Schema as JsonNode
   */
  @Transactional(readOnly = true)
  public JsonNode generateJsonSchema(Long entityTypeId) {
    EntityType entityType = entityTypeRepository.findById(entityTypeId).orElseThrow(
        () -> new EntityNotFoundException(String.format("EntityType with id %d not found", entityTypeId)));

    return generateSchemaForEntityType(entityType, new HashSet<>());
  }

  /**
   * Recursively generate JSON Schema for an EntityType
   *
   * @param entityType   The EntityType to process
   * @param processedIds Set of already processed EntityType IDs to avoid cycles
   * @return JSON Schema as ObjectNode
   */
  private ObjectNode generateSchemaForEntityType(EntityType entityType, Set<Long> processedIds) {
    if(processedIds.contains(entityType.getId())) {
      // Avoid infinite recursion
      ObjectNode ref = objectMapper.createObjectNode();
      ref.put(REF_KEY, DEFINITIONS_PREFIX + entityType.getCode());
      return ref;
    }

    processedIds.add(entityType.getId());

    ObjectNode schema = objectMapper.createObjectNode();
    schema.put(SCHEMA_KEY, SCHEMA_DRAFT_07_URI);
    schema.put(TITLE_KEY, entityType.getName());
    schema.put(TYPE_KEY, TYPE_OBJECT);

    if(entityType.getDescription() != null && !entityType.getDescription().isEmpty()) {
      schema.put(DESCRIPTION_KEY, entityType.getDescription());
    }

    // Add properties from PropertyTypes
    ObjectNode properties = objectMapper.createObjectNode();
    ArrayNode required = objectMapper.createArrayNode();

    // Add standard entity properties
    addStandardProperties(properties);

    // Add custom properties from PropertyTypes
    if(entityType.getPropertyTypes() != null) {
      for(PropertyType propertyType : entityType.getPropertyTypes()) {
        String propertyName = propertyType.getCode();
        ObjectNode propertySchema = createPropertySchema(propertyType);
        properties.set(propertyName, propertySchema);

        if(Boolean.TRUE.equals(propertyType.getRequired())) {
          required.add(propertyName);
        }
      }
    }

    schema.set(PROPERTIES_KEY, properties);

    if(!required.isEmpty()) {
      schema.set(REQUIRED_KEY, required);
    }

    // Add child entity types based on parentIds
    addChildEntityTypes(schema, entityType, processedIds);

    return schema;
  }

  /**
   * Add standard entity properties (id, name, description, etc.)
   */
  private void addStandardProperties(ObjectNode properties) {
    ObjectNode idSchema = objectMapper.createObjectNode();
    idSchema.put(TYPE_KEY, TYPE_INTEGER);
    idSchema.put(DESCRIPTION_KEY, getMessage(MSG_KEY_ENTITY_ID));
    idSchema.put(TITLE_KEY, getMessage(MSG_KEY_UNIQUE_ID));
    properties.set(PROP_ID, idSchema);

    ObjectNode nameSchema = objectMapper.createObjectNode();
    nameSchema.put(TYPE_KEY, TYPE_STRING);
    nameSchema.put(DESCRIPTION_KEY, getMessage(MSG_KEY_ENTITY_NAME));
    properties.set(PROP_NAME, nameSchema);

    ObjectNode descriptionSchema = objectMapper.createObjectNode();
    descriptionSchema.put(TYPE_KEY, TYPE_STRING);
    descriptionSchema.put(DESCRIPTION_KEY, getMessage(MSG_KEY_ENTITY_DESCRIPTION));
    properties.set(PROP_DESCRIPTION, descriptionSchema);

    ObjectNode createdDateSchema = objectMapper.createObjectNode();
    createdDateSchema.put(TYPE_KEY, TYPE_STRING);
    createdDateSchema.put(FORMAT_KEY, FORMAT_DATE_TIME);
    createdDateSchema.put(DESCRIPTION_KEY, getMessage(MSG_KEY_CREATION_DATE));
    properties.set(PROP_CREATED_DATE, createdDateSchema);

    ObjectNode lastModifiedDateSchema = objectMapper.createObjectNode();
    lastModifiedDateSchema.put(TYPE_KEY, TYPE_STRING);
    lastModifiedDateSchema.put(FORMAT_KEY, FORMAT_DATE_TIME);
    lastModifiedDateSchema.put(DESCRIPTION_KEY, getMessage(MSG_KEY_LAST_MODIFICATION_DATE));
    properties.set(PROP_LAST_MODIFIED_DATE, lastModifiedDateSchema);
  }

  /**
   * Create JSON Schema for a PropertyType
   */
  private ObjectNode createPropertySchema(PropertyType propertyType) {
    ObjectNode propertySchema = objectMapper.createObjectNode();

    // Handle cardinality
    boolean isMultivalued = Cardinality.MULTIVALUED.equals(propertyType.getCardinality());

    propertySchema.put(TITLE_KEY, propertyType.getName());
    if(isMultivalued) {
      propertySchema.put(TYPE_KEY, TYPE_ARRAY);
      ObjectNode items = objectMapper.createObjectNode();
      items.put(TYPE_KEY, mapPropertyTypeToJsonType(propertyType.getType()));
      addTypeSpecificConstraints(items, propertyType);
      propertySchema.set(ITEMS_KEY, items);
    }
    else {
      propertySchema.put(TYPE_KEY, mapPropertyTypeToJsonType(propertyType.getType()));
      addTypeSpecificConstraints(propertySchema, propertyType);
    }

    if(propertyType.getDescription() != null && !propertyType.getDescription().isEmpty()) {
      propertySchema.put(DESCRIPTION_KEY, propertyType.getDescription());
    }

    return propertySchema;
  }

  /**
   * Add type-specific constraints (format, pattern, etc.)
   */
  private void addTypeSpecificConstraints(ObjectNode schema, PropertyType propertyType) {
    PropertyTypeType type = propertyType.getType();

    switch( type ) {
      case DATETIME:
        schema.put(FORMAT_KEY, FORMAT_DATE_TIME);
        break;
      case INTEGER:
        // Could add minimum/maximum if available
        break;
      case DECIMAL:
        // Could add minimum/maximum if available
        break;
      default:
        // No specific constraints
        break;
    }
  }

  /**
   * Map PropertyTypeType to JSON Schema type
   */
  private String mapPropertyTypeToJsonType(PropertyTypeType propertyType) {
    if(propertyType == null) {
      return TYPE_STRING;
    }

    return switch( propertyType ) {
      case STRING, DATETIME -> TYPE_STRING;
      case INTEGER -> TYPE_INTEGER;
      case DECIMAL -> TYPE_NUMBER;
      case BOOLEAN -> TYPE_BOOLEAN;
    };
  }

  /**
   * Add child entity types to the schema based on parentIds relationship
   */
  private void addChildEntityTypes(ObjectNode schema, EntityType parentEntityType, Set<Long> processedIds) {
    // Find all entity types that have this entityType as a parent
    List<EntityType> allEntityTypes = entityTypeRepository.findAll();
    List<EntityType> childEntityTypes =
        allEntityTypes.stream().filter(et -> et.getParentIds() != null && et.getParentIds().contains(parentEntityType.getId())).toList();

    if(childEntityTypes.isEmpty()) {
      return;
    }

    // Add children property as an array of child schemas
    ObjectNode properties = (ObjectNode) schema.get(PROPERTIES_KEY);
    if(properties == null) {
      properties = objectMapper.createObjectNode();
      schema.set(PROPERTIES_KEY, properties);
    }

    ObjectNode childrenSchema = objectMapper.createObjectNode();
    childrenSchema.put(TYPE_KEY, TYPE_ARRAY);
    childrenSchema.put(DESCRIPTION_KEY, getMessage(MSG_KEY_CHILD_ENTITIES));

    // Create a oneOf array for different child types
    ArrayNode oneOf = objectMapper.createArrayNode();

    for(EntityType childType : childEntityTypes) {
      ObjectNode childSchema = generateSchemaForEntityType(childType, new HashSet<>(processedIds));
      oneOf.add(childSchema);
    }

    if(oneOf.size() == 1) {
      // Only one child type, use it directly
      childrenSchema.set(ITEMS_KEY, oneOf.get(0));
    }
    else {
      // Multiple child types, use oneOf
      ObjectNode items = objectMapper.createObjectNode();
      items.set(ONE_OF_KEY, oneOf);
      childrenSchema.set(ITEMS_KEY, items);
    }

    properties.set(PROP_CHILDREN, childrenSchema);
  }

  /**
   * Get message from MessageSource using current locale
   *
   * @param key The message key
   * @return The localized message
   */
  private String getMessage(String key) {
    return messageSource.getMessage(key, null, LocaleContextHolder.getLocale());
  }
}
