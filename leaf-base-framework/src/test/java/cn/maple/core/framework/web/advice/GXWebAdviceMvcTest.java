package cn.maple.core.framework.web.advice;

import cn.maple.core.framework.dto.protocol.req.GXBaseReqProtocol;
import cn.maple.core.framework.util.GXResultUtils;
import cn.maple.core.framework.web.config.GXHandlerMethodArgumentResolverConfigurer;
import cn.maple.core.framework.web.support.GXCustomerHandlerMethodArgumentResolver;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        classes = GXWebAdviceMvcTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
class GXWebAdviceMvcTest {
    private final MockMvc mockMvc;

    @Autowired
    GXWebAdviceMvcTest(WebApplicationContext webApplicationContext) {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
    }

    @Test
    void requestBodyAdviceRunsInMvcRequestFlow() throws Exception {
        mockMvc.perform(post("/web-advice/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"maple\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));
    }

    @Test
    void customArgumentResolverRunsInMvcRequestFlow() throws Exception {
        mockMvc.perform(post("/web-advice/resolve"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("resolved-value"));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import({
            GXRequestBodyAdvice.class,
            GXResponseBodyAdvice.class,
            GXHandlerMethodArgumentResolverConfigurer.class,
            TestController.class
    })
    static class TestApplication {
        @Bean
        GXCustomerHandlerMethodArgumentResolver testArgumentResolver() {
            return new TestArgumentResolver();
        }
    }

    @RestController
    static class TestController {
        @PostMapping("/web-advice/verify")
        GXResultUtils<Boolean> verify(@RequestBody TestRequest body) {
            return GXResultUtils.ok(body.verified);
        }

        @PostMapping("/web-advice/resolve")
        GXResultUtils<String> resolve(@TestArgument String value) {
            return GXResultUtils.ok("success", value);
        }
    }

    @Target(ElementType.PARAMETER)
    @Retention(RetentionPolicy.RUNTIME)
    @interface TestArgument {
    }

    static class TestArgumentResolver implements GXCustomerHandlerMethodArgumentResolver {
        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            return parameter.hasParameterAnnotation(TestArgument.class);
        }

        @Override
        public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                      NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
            return "resolved-value";
        }
    }

    static class TestRequest extends GXBaseReqProtocol {
        public String name;
        public boolean verified;

        protected void verify() {
            verified = true;
        }
    }
}
