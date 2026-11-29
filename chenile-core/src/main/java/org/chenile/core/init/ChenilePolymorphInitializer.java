package org.chenile.core.init;

import org.chenile.base.exception.ConfigurationException;
import org.chenile.core.errorcodes.ErrorCodes;
import org.chenile.core.model.ChenileConfiguration;
import org.chenile.core.model.ChenileServiceDefinition;
import org.chenile.core.model.OperationDefinition;
import org.chenile.core.polymorph.ChenilePolymorphProvider;
import org.chenile.core.polymorph.ChenilePolymorphVariant;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationContext;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Resolves the published contract of every operation once, at startup:
 * <ul>
 *   <li>the contract name (explicit, else <code>&lt;serviceId&gt;_&lt;operationName&gt;</code>) and the
 *   description (explicit, else the service's description, else generated text);</li>
 *   <li>for a polymorphic operation, its provider and variants. The provider is the bean named by
 *   {@code @ChenilePolymorph} (or JSON <code>"polymorph"</code>), otherwise the operation's body type selector
 *   if it implements {@link ChenilePolymorphProvider}.</li>
 * </ul>
 * Variants are validated: each needs a unique name, and no two may have the same selecting values. A variant
 * without a description gets the operation's description.
 * <p>{@link #initialize()} may be called early by a consumer that needs the contract during startup (MCP does);
 * operations registered later are resolved when all singletons have been created.</p>
 */
public class ChenilePolymorphInitializer implements SmartInitializingSingleton {
	private final ChenileConfiguration chenileConfiguration;
	private final ApplicationContext applicationContext;
	private final Set<OperationDefinition> resolved = Collections.newSetFromMap(new IdentityHashMap<>());

	public ChenilePolymorphInitializer(ChenileConfiguration chenileConfiguration,
			ApplicationContext applicationContext) {
		this.chenileConfiguration = chenileConfiguration;
		this.applicationContext = applicationContext;
	}

	@Override
	public void afterSingletonsInstantiated() {
		initialize();
	}

	/** Resolves every registered operation that has not been resolved yet. */
	public synchronized void initialize() {
		for (ChenileServiceDefinition serviceDefinition : chenileConfiguration.getServices().values()) {
			if (serviceDefinition.getOperations() == null) continue;
			for (OperationDefinition operationDefinition : serviceDefinition.getOperations()) {
				if (!resolved.add(operationDefinition)) continue;
				resolveNameAndDescription(serviceDefinition, operationDefinition);
				ChenilePolymorphProvider provider = findProvider(serviceDefinition, operationDefinition);
				if (provider == null) continue;
				operationDefinition.setPolymorphProvider(provider);
				operationDefinition.setVariants(computeVariants(serviceDefinition, operationDefinition, provider));
			}
		}
	}

	private void resolveNameAndDescription(ChenileServiceDefinition serviceDefinition,
			OperationDefinition operationDefinition) {
		if (isBlank(operationDefinition.getContractName())) {
			operationDefinition.setContractName(serviceDefinition.getId() + "_" + operationDefinition.getName());
		}
		if (!isBlank(operationDefinition.getDescription())) return;
		operationDefinition.setDescription(isBlank(serviceDefinition.getDescription())
				? "Chenile service " + serviceDefinition.getId() + " operation " + operationDefinition.getName()
				: serviceDefinition.getDescription());
	}

	private ChenilePolymorphProvider findProvider(ChenileServiceDefinition serviceDefinition,
			OperationDefinition operationDefinition) {
		String named = operationDefinition.getPolymorph();
		if (!isBlank(named)) {
			if (!applicationContext.containsBean(named)) {
				throw new ConfigurationException(ErrorCodes.POLYMORPH_PROVIDER_NOT_FOUND.getSubError(),
						new Object[]{named, serviceDefinition.getId(), operationDefinition.getName()});
			}
			if (!(applicationContext.getBean(named) instanceof ChenilePolymorphProvider provider)) {
				throw new ConfigurationException(ErrorCodes.NOT_INSTANCE_POLYMORPH_PROVIDER.getSubError(),
						new Object[]{named, serviceDefinition.getId(), operationDefinition.getName()});
			}
			return provider;
		}
		ChenilePolymorphProvider found = null;
		String foundName = null;
		for (String selectorName : selectorNames(serviceDefinition, operationDefinition)) {
			if (!applicationContext.containsBean(selectorName)) continue;
			if (!(applicationContext.getBean(selectorName) instanceof ChenilePolymorphProvider provider)) continue;
			if (found != null) {
				throw new ConfigurationException(ErrorCodes.MULTIPLE_POLYMORPH_SELECTORS.getSubError(),
						new Object[]{serviceDefinition.getId(), operationDefinition.getName(), foundName, selectorName});
			}
			found = provider;
			foundName = selectorName;
		}
		return found;
	}

	/** The operation's body type selectors, or the service's if the operation has none. */
	private List<String> selectorNames(ChenileServiceDefinition serviceDefinition,
			OperationDefinition operationDefinition) {
		String[] names = operationDefinition.getBodyTypeSelectorComponentNames();
		if (names != null && names.length > 0) return Arrays.asList(names);
		String serviceSelectors = serviceDefinition.getBodyTypeSelectorComponentName();
		if (isBlank(serviceSelectors)) return List.of();
		return Arrays.stream(serviceSelectors.split(",")).map(String::trim).filter(n -> !n.isEmpty()).toList();
	}

	private List<ChenilePolymorphVariant> computeVariants(ChenileServiceDefinition serviceDefinition,
			OperationDefinition operationDefinition, ChenilePolymorphProvider provider) {
		List<ChenilePolymorphVariant> variants = provider.getVariants(serviceDefinition, operationDefinition);
		if (variants == null || variants.isEmpty()) return List.of();
		Set<String> names = new HashSet<>();
		Set<List<Object>> selectingValues = new HashSet<>();
		List<ChenilePolymorphVariant> result = new ArrayList<>();
		for (ChenilePolymorphVariant variant : variants) {
			Object[] where = {serviceDefinition.getId(), operationDefinition.getName()};
			if (isBlank(variant.name())) {
				throw new ConfigurationException(ErrorCodes.POLYMORPH_VARIANT_NAME_MISSING.getSubError(), where);
			}
			Object[] which = {variant.name(), serviceDefinition.getId(), operationDefinition.getName()};
			if (!names.add(variant.name())) {
				throw new ConfigurationException(ErrorCodes.DUPLICATE_POLYMORPH_VARIANT_NAME.getSubError(), which);
			}
			if (!selectingValues.add(Arrays.asList(variant.fixedParameterValues(), variant.bodyDiscriminator()))) {
				throw new ConfigurationException(ErrorCodes.AMBIGUOUS_POLYMORPH_VARIANTS.getSubError(), which);
			}
			result.add(isBlank(variant.description())
					? variant.withDescription(operationDefinition.getDescription()) : variant);
		}
		return List.copyOf(result);
	}

	private boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
