package hqr.o365.ctrl;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Entry point for the bundled React UI.
 */
@Controller
public class WebUiController {

    @GetMapping("/app")
    public String app() {
        return "redirect:/app/";
    }

    @GetMapping("/app/")
    public String appIndex() {
        return "forward:/app/index.html";
    }

    @ResponseBody
    @GetMapping(value = "/app/site.webmanifest", produces = "application/manifest+json")
    public Resource manifest() {
        return new ClassPathResource("static/app/site.webmanifest");
    }
}
