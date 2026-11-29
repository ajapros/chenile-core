package org.chenile.core.model;

import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.chenile.core.context.ChenileExchange;
import org.chenile.core.service.HealthChecker;
import org.chenile.core.service.ServiceSelector;
import org.chenile.owiz.Command;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Defines a chenile service. A chenile service is more than its implementation. It is
 * a construct that exposes an interface and an implementation. A service comes equipped
 * with policies that are enforced by specific last mile interceptors. Please see the details in
 * <a href="https://chenile.org/chenile-service-design.html">Chenile Service Definition.</a>
 */
public class ChenileServiceDefinition  {
	public String getBaseUrl() {
		return baseUrl;
	}

	public void setBaseUrl(String baseUrl) {
		this.baseUrl = baseUrl;
	}

	private String baseUrl;
	@JsonIgnore
	private Object serviceReference;
	private String name;
	private String serviceSelector;
	@JsonIgnore
	private ServiceSelector serviceSelectorComponent;
	private String mockName;
	@JsonIgnore
	private Object mockServiceReference;
	private String healthCheckerName;
	@JsonIgnore
	private HealthChecker healthChecker;
	private String id;
    private String moduleName;
    private String version;
    private String serviceModule;
    private String bluePrintName;
	/** Whether this local definition is published to the remote service registry. */
	private boolean registerInServiceRegistry = true;
    private Map<String,String> additionalAttributes = new HashMap<>();
    private List<OperationDefinition> operations;
    private List<String> interceptorComponentNames;
    @JsonIgnore
    private List<Command<ChenileExchange>> interceptorCommands = new ArrayList<Command<ChenileExchange>>();
    private List<String> clientInterceptorComponentNames;
    @JsonIgnore
    private List<Command<ChenileExchange>> clientInterceptorCommands = new ArrayList<Command<ChenileExchange>>();
	protected Command<ChenileExchange> bodyTypeSelector;
	protected String bodyTypeSelectorComponentName;
	private final Map<String,Object> extensions = new HashMap<>();
	private final Map<Class<? extends Annotation>, Annotation> extensionsAsAnnotation = new HashMap<>();
	// a trajectory ID  to TrajectoryOverride mapping if this service is over-ridden for a particular trajectory
	// the entry does not exist for trajectories that are not over-riding this particular service
	private Map<String,TrajectoryOverride> trajectoryOverrides = new HashMap<>();

	public Class<?> getInterfaceClass() {
		return interfaceClass;
	}

	public void setInterfaceClass(Class<?> clazz) {
		this.interfaceClass = clazz;
	}

	private Class<?> interfaceClass;


	public String getBodyTypeSelectorComponentName() {
		return bodyTypeSelectorComponentName;
	}
	
	@JsonIgnore
	public Object getMockServiceReference() {
		return mockServiceReference;
	}

	public void setBodyTypeSelectorComponentName(String bodyTypeSelectorComponentName) {
		this.bodyTypeSelectorComponentName = bodyTypeSelectorComponentName;
	}

	public void setBodyTypeSelector(Command<ChenileExchange> bodyTypeSelector) {
		this.bodyTypeSelector = bodyTypeSelector;
	}

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

	public String getServiceSelector() {
		return serviceSelector;
	}

	public void setServiceSelector(String serviceSelector) {
		this.serviceSelector = serviceSelector;
	}

	@JsonIgnore
	public ServiceSelector getServiceSelectorComponent() {
		return serviceSelectorComponent;
	}

	public void setServiceSelectorComponent(ServiceSelector serviceSelectorComponent) {
		this.serviceSelectorComponent = serviceSelectorComponent;
	}

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public List<OperationDefinition> getOperations() {
        return operations;
    }

    public void setOperations(List<OperationDefinition> operations) {
        this.operations = operations;
        // set this service name into every one of the operation definition
        for (OperationDefinition od: operations) {
        	od.setServiceName(name);
        	
        }
    }

	public List<Command<ChenileExchange>> getInterceptorCommands() {
		return this.interceptorCommands;
	}

	public List<String> getInterceptorComponentNames() {
		return interceptorComponentNames;
	}

	public void setInterceptorComponentNames(List<String> interceptorComponentNames) {
		this.interceptorComponentNames = interceptorComponentNames;
	}

	public void setInterceptorCommands(List<Command<ChenileExchange>> interceptorCommands) {
		this.interceptorCommands = interceptorCommands;
	}
	@Override
	public String toString() {
		return "ChenileServiceDefinition [name=" + name + ", id=" + id + "]";
	}

	@JsonIgnore
	public Object getServiceReference() {
		return serviceReference;
	}

	public void setServiceReference(Object serviceReference) {
		this.serviceReference = serviceReference;
	}

	@JsonIgnore
	public Command<ChenileExchange> getBodyTypeSelector() {
		return bodyTypeSelector;
	}

	@JsonIgnore
	public String getModuleName() {
		return moduleName;
	}

	public void setModuleName(String moduleName) {
		this.moduleName = moduleName;
	}

	@JsonProperty("monolithName")
	public String getMonolithName() {
		return moduleName;
	}

	@JsonProperty("monolithName")
	@JsonAlias("moduleName")
	public void setMonolithName(String monolithName) {
		this.moduleName = monolithName;
	}

	public List<String> getClientInterceptorComponentNames() {
		return clientInterceptorComponentNames;
	}

	public void setClientInterceptorComponentNames(List<String> clientInterceptorComponentNames) {
		this.clientInterceptorComponentNames = clientInterceptorComponentNames;
	}

	public List<Command<ChenileExchange>> getClientInterceptorCommands() {
		return clientInterceptorCommands;
	}

	public void setClientInterceptorCommands(List<Command<ChenileExchange>> clientInterceptorCommands) {
		this.clientInterceptorCommands = clientInterceptorCommands;
	}

	public String getMockName() {
		return this.mockName;
	}
	
	public void setMockName(String name) {
		this.mockName = name;
	}

	public void setMockServiceReference(Object bean) {
		this.mockServiceReference = bean;		
	}

	public String getVersion() {
		return version;
	}

	public void setVersion(String version) {
		this.version = version;
	}

	@JsonProperty("serviceModule")
	public String getServiceModule() {
		return serviceModule;
	}

	@JsonProperty("serviceModule")
	public void setServiceModule(String serviceModule) {
		this.serviceModule = serviceModule;
	}

	public String getBluePrintName() {
		return bluePrintName;
	}

	public void setBluePrintName(String bluePrintName) {
		this.bluePrintName = bluePrintName;
	}

	public boolean isRegisterInServiceRegistry() {
		return registerInServiceRegistry;
	}

	public void setRegisterInServiceRegistry(boolean registerInServiceRegistry) {
		this.registerInServiceRegistry = registerInServiceRegistry;
	}

	public Map<String, String> getAdditionalAttributes() {
		return additionalAttributes;
	}

	public void setAdditionalAttributes(Map<String, String> additionalAttributes) {
		this.additionalAttributes = additionalAttributes == null ? new HashMap<>() : new HashMap<>(additionalAttributes);
	}

	@JsonIgnore
	public HealthChecker getHealthChecker() {
		return this.healthChecker;
	}
	
	public void  setHealthChecker(HealthChecker healthChecker) {
		this.healthChecker = healthChecker;
	}

	public String getHealthCheckerName() {
		return healthCheckerName;
	}

	public void setHealthCheckerName(String healthCheckerName) {
		this.healthCheckerName = healthCheckerName;
	}

	public void putExtension(String key, Object value) {
		extensions.put(key,value);		
	}
	@Deprecated
	public Object getExtension(String key) {
		return extensions.get(key);		
	}
	@Deprecated
	@JsonIgnore
	public Map<String,Object> getExtensions() {
		return this.extensions;
	}

	public void putExtensionAsAnnotation(Class<? extends Annotation> klass, Annotation annotation) {
		extensionsAsAnnotation.put(klass,annotation);
	}

	@SuppressWarnings("unchecked")
	public <T extends Annotation> T getExtensionAsAnnotation(Class<T> klass) {
		return (T)extensionsAsAnnotation.get(klass);
	}

	@JsonIgnore
	public Map<String,TrajectoryOverride> getTrajectoryOverrides() {
		return trajectoryOverrides;
	}

	public void setTrajectoryOverrides(Map<String,TrajectoryOverride> trajectoryOverrides) {
		this.trajectoryOverrides = trajectoryOverrides;
	}

	/** A description of the service, used as the default description of its operations. */
	private String description;

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}
}
