package hqr.o365.ctrl;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import hqr.o365.config.RateLimitService;
import hqr.o365.service.CallBackService;

/**
 * WeChat callback used only when WX_CALLBACK_IND=Y.
 */
@Controller
public class CallbackController {

    @Autowired
    private CallBackService callbackService;

    @Autowired
    private RateLimitService rateLimitService;

    @ResponseBody
    @RequestMapping("/callback")
    public ResponseEntity<String> callback(HttpServletRequest request, @RequestBody(required = false) String body) {
        String ip = request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
        if (!rateLimitService.allow("wx-callback:" + ip, 120, 60_000L)) {
            return ResponseEntity.status(429).body("rate limited");
        }
        return ResponseEntity.ok(callbackService.handleCallBack(request, body));
    }
}
