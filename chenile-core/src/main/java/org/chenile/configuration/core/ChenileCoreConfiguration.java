package org.chenile.configuration.core;


import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.chenile.core.context.ChenileExchange;
import org.chenile.core.context.ChenileExchangeBuilder;
import org.chenile.core.context.ContextContainer;
import org.chenile.core.context.PopulateContextContainer;
import org.chenile.core.entrypoint.ChenileEntryPoint;
import org.chenile.core.event.EventLogger;
import org.chenile.core.event.EventProcessor;
import org.chenile.core.external.ChenileExternalClient;
import org.chenile.core.external.ExternalApiPublisher;
import org.chenile.core.external.ExternalApiLogSupport;
import org.chenile.core.external.ExternalApiProperties;
import org.chenile.core.external.NoopExternalApiPublisher;
import org.chenile.core.init.*;
import org.chenile.core.interceptors.*;
import org.chenile.core.interceptors.interpolations.*;
import org.chenile.core.model.ChenileConfiguration;
import org.chenile.core.service.ChenileInfoService;
import org.chenile.core.service.ChenileInfoServiceImpl;
import org.chenile.core.service.InfoHealthChecker;
import org.chenile.core.transform.SubclassBodyTypeSelector;
import org.chenile.core.transform.SubclassRegistry;
import org.chenile.core.transform.TransformationClassSelector;
import org.chenile.core.schema.ChenileJsonSchemaGenerator;
import org.chenile.core.transform.JsonTransformer;
import org.chenile.owiz.BeanFactoryAdapter;
import org.chenile.owiz.Command;
import org.chenile.owiz.OrchExecutor;
import org.chenile.owiz.config.impl.XmlOrchConfigurator;
import org.chenile.owiz.impl.Chain;
import org.chenile.owiz.impl.FilterChain;
import org.chenile.owiz.impl.OrchExecutorImpl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.web.client.RestTemplate;

/**
 Class creates a bunch of Spring Beans. These beans are required for Chenile core.
 */
@Configuration
@PropertySource("classpath:${chenile.properties:chenile.properties}")
public class ChenileCoreConfiguration {
	private static final Logger logger = LoggerFactory.getLogger(ChenileCoreConfiguration.class);

	@Value("${chenile.base.url}")
	private String baseUrl;
	@Value("${chenile.service.json.package}")
	private String chenileServiceJsonResources;
	
	@Value("${chenile.event.json.package}")
	private Resource[] chenileEventJsonResources;
	
	@Value("${chenile.interceptors.path}")
	private String chenileInterceptorsPath;
	
	@Value("${chenile.trajectory.json.package:}")
	private String chenileTrajectoryJsonResources;
	
	@Value("${chenile.monolith.name:}")
	private String monolithName;

	@Value("${chenile.module.name:}")
	private String moduleName;
	
	@Value("${chenile.pre.processors}")
	private String preProcessors;
	
	@Value("${chenile.post.processors}")
	private String postProcessors;
	
	@Value("${chenile.interceptors.validate-on-startup:true}")
	private boolean validateInterceptorsOnStartup;

	@Value("${chenile.exception.handler:chenileExceptionHandler}")
	private String exceptionHandlerName;

	@Value("${chenile.transform.selector-fallback:true}")
	private boolean selectorFallback;

	@Value("${chenile.transformers:jsonTransformer}")
	private String transformerNames;
	
	@Value("${chenile.event.logger:eventLogger}")
	private String eventLoggerName;

	@Value("${chenile.external-api.logging.enabled:true}")
	private boolean externalApiLoggingEnabled;

	@Value("${chenile.external-api.logging.inbound-topic:}")
	private String externalApiInboundTopic;

	@Value("${chenile.external-api.logging.outbound-topic:}")
	private String externalApiOutboundTopic;

	@Value("${chenile.external-api.logging.max-payload-bytes:65536}")
	private int externalApiMaxPayloadBytes;

	@Value("${chenile.external-api.logging.masked-headers:Authorization,x-Authorization}")
	private String externalApiMaskedHeaders;
	
	
	Resource[] toResources(String resourceList) throws IOException{
		PathMatchingResourcePatternResolver resourceLoader = new PathMatchingResourcePatternResolver();
		
		List<Resource> resources = new ArrayList<>();
		if (resourceList == null || resourceList.isEmpty())
			return new Resource[] {};
		for(String resourcePattern: resourceList.split(",")) {
			Resource[] r = resourceLoader.getResources(resourcePattern);
			resources.addAll(Arrays.asList(r));
		}
		return resources.toArray(new Resource[] {});
	}
	
	@Autowired EventLogger eventLogger;
	
	@Autowired ApplicationContext applicationContext;

	private String resolveMonolithName() {
		boolean hasMonolithName = monolithName != null && !monolithName.isBlank();
		boolean hasModuleName = moduleName != null && !moduleName.isBlank();
		if (hasMonolithName) {
			if (hasModuleName && !monolithName.equals(moduleName)) {
				logger.warn("Both chenile.monolith.name and deprecated chenile.module.name are configured. Using chenile.monolith.name={}", monolithName);
			}
			return monolithName;
		}
		if (hasModuleName) {
			logger.warn("chenile.module.name is deprecated. Use chenile.monolith.name instead.");
			return moduleName;
		}
		throw new IllegalStateException("Either chenile.monolith.name or chenile.module.name must be configured");
	}
	
    @Bean
    public ChenileConfiguration chenileServiceConfiguration(){
        ChenileConfiguration configuration = new ChenileConfiguration(resolveMonolithName(),applicationContext);
		configuration.setBaseUrl(baseUrl);
        configuration.addPreProcessors(preProcessors);
        configuration.addPostProcessors(postProcessors);
		configuration.addTransformers(transformerNames);
        configuration.setChenileExceptionHandlerName(exceptionHandlerName);
        configuration.setEventLoggerName(eventLoggerName);
        return configuration;
    }

	@Bean
	public ChenileInterceptorValidator chenileInterceptorValidator(ChenileConfiguration chenileConfiguration) {
		return new ChenileInterceptorValidator(chenileConfiguration, validateInterceptorsOnStartup);
	}

	@Bean
	ContextContainer  contextContainer(){
		return ContextContainer.CONTEXT_CONTAINER;
	}

	@Bean
	ValidateCopyHeaders validateCopyHeaders(){
		return new ValidateCopyHeaders();
	}


	@Bean
	public PopulateContextContainer populateContextContainer() {
		return new PopulateContextContainer();
	}
    
    @Bean
    public ChenileServiceInitializer chenileServiceInitializer(ApplicationContext ac, ChenileConfiguration chenileConfiguration)throws IOException {
    	return new ChenileServiceInitializer(toResources(chenileServiceJsonResources),ac,chenileConfiguration);
    }

	@Bean(name = "coreAnnotationChenileServiceInitializer")
	public AnnotationChenileServiceInitializer annotationChenileServiceInitializer(ApplicationContext ac,
			ChenileConfiguration chenileConfiguration) {
		return new AnnotationChenileServiceInitializer(ac, chenileConfiguration);
	}
    
    @Bean
    public ChenileEventInitializer chenileEventInitializer() {
    	return new ChenileEventInitializer(chenileEventJsonResources);
    }
    
    @Bean
    public ChenileTrajectoryInitializer chenileTrajectoryInitializer()throws IOException {
    	return new ChenileTrajectoryInitializer(toResources(chenileTrajectoryJsonResources));
    }
    
    @Bean
    public ChenileEventSubscribersInitializer chenileEventSubscribersInitializer() {
    	return new ChenileEventSubscribersInitializer();
    }
    
    @Bean 
    public ChenileEntryPoint chenileEntryPoint() {
    	return new ChenileEntryPoint();
    }
    
    @Bean
    public ServiceInvoker serviceInvoker() {
    	return new ServiceInvoker();
    }
    
    @Bean
    public ConstructServiceReference constructServiceReference() {
    	return new ConstructServiceReference();
    }
    
    @Bean
    public OrchExecutor<ChenileExchange> chenileOrchExecutor() throws Exception {
    	XmlOrchConfigurator<ChenileExchange> xmlOrchConfigurator = new XmlOrchConfigurator<ChenileExchange>();
    	xmlOrchConfigurator.setBeanFactoryAdapter(new BeanFactoryAdapter() {		
			@Override
			public Object lookup(String componentName) {
				return applicationContext.getBean(componentName);
			}
		});
		xmlOrchConfigurator.setFilename(chenileInterceptorsPath);
		OrchExecutorImpl<ChenileExchange> executor = new OrchExecutorImpl<ChenileExchange>();
		executor.setOrchConfigurator(xmlOrchConfigurator);
		return executor;		
    }

	@Bean public Chain<ChenileExchange> chenileHighway(){
    	return new Chain<ChenileExchange>();
    }

    /* 
     *  The jsonTransformer - that can be replaced or supplemented with other transformers
     */
    @Bean public JsonTransformer jsonTransformer() {
    	return new JsonTransformer();
    }
    
    @Bean public TransformationClassSelector transformationClassSelector() {
		return new TransformationClassSelector(selectorFallback);
    }

	/**
	 * Resolves every operation's contract name and description, and the variants of polymorphic operations,
	 * at startup.
	 */
	@Bean public ChenilePolymorphInitializer chenilePolymorphInitializer(ChenileConfiguration chenileConfiguration) {
		return new ChenilePolymorphInitializer(chenileConfiguration, applicationContext);
	}

	/** The JSON Schema (Draft 2020-12) generator shared by MCP, OpenAPI and the service registry. */
	@Bean public ChenileJsonSchemaGenerator chenileJsonSchemaGenerator() {
		return new ChenileJsonSchemaGenerator();
	}
   
	@Bean public EventProcessor chenileEventProcessor() {
		return new EventProcessor();
	}
	
	@Bean public FilterChain<ChenileExchange> chenileInterceptorChain() {
		return new FilterChain<ChenileExchange>();
	}

	@Bean public ChenileExchangeBuilder chenileExchangeBuilder() {
		return new ChenileExchangeBuilder();
	}
	
	@Bean public ChenileExceptionHandler chenileExceptionHandler() {
		return new ChenileExceptionHandler();
	}
	

	@Bean public ChenileInfoService infoService() {
		return new ChenileInfoServiceImpl();
	}
	
	@Bean public InfoHealthChecker infoHealthChecker() {
		return new InfoHealthChecker();
	}
	
	// All interpolation commands below
	@Bean public Command<ChenileExchange> exceptionHandlerInterpolation(){
		return new ExceptionHandlerInterpolation(); 
	}
	
	@Bean public Command<ChenileExchange> preProcessorsInterpolation(){
		return new PreProcessorsInterpolation(); 
	}

	@Bean public Command<ChenileExchange> transformersInterpolation(){
		return new TransformersInterpolation();
	}
	
	@Bean public Command<ChenileExchange> postProcessorsInterpolation(){
		return new PostProcessorsInterpolation(); 
	}
	
	@Bean public Command<ChenileExchange> operationSpecificProcessorsInterpolation(){
		return new OperationSpecificProcessorsInterpolation(); 
	}
	
	@Bean public Command<ChenileExchange> serviceSpecificProcessorsInterpolation(){
		return new ServiceSpecificProcessorsInterpolation(); 
	}
	
	@Bean public GenericResponseBuilder genericResponseBuilder() {
		return new GenericResponseBuilder();
	}

	@Bean public SubclassRegistry subclassRegistry(){
		return new SubclassRegistry();
	}
	@Bean public SubclassBodyTypeSelector subclassBodyTypeSelector(){
		return new SubclassBodyTypeSelector();
	}
	@Bean public LogOutput logOutput(){
		return new LogOutput();
	}

	@Bean public ExternalApiProperties externalApiProperties() {
		return new ExternalApiProperties(externalApiLoggingEnabled, externalApiInboundTopic,
				externalApiOutboundTopic, externalApiMaxPayloadBytes, externalApiMaskedHeaders);
	}

	@Bean public ExternalApiLogSupport externalApiLogSupport(ExternalApiProperties externalApiProperties) {
		return new ExternalApiLogSupport(externalApiProperties);
	}

	@Bean
	@ConditionalOnMissingBean(ExternalApiPublisher.class)
	@ConditionalOnProperty(prefix = "chenile.external-api.logging", name = "publisher",
			havingValue = "none", matchIfMissing = true)
	public ExternalApiPublisher externalApiPublisher() {
		return new NoopExternalApiPublisher();
	}

	@Bean public ChenileExternalClient chenileExternalClient(
			ExternalApiPublisher externalApiPublisher, ExternalApiProperties externalApiProperties,
			ExternalApiLogSupport externalApiLogSupport) {
		return new ChenileExternalClient(new RestTemplate(), externalApiPublisher,
				externalApiProperties, externalApiLogSupport);
	}
}
