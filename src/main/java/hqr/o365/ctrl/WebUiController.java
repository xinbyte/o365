package hqr.o365.ctrl;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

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
}
