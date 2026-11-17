package hqr.o365.ctrl;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import hqr.o365.service.CallBackService;

/**
 * WeChat callback used only when WX_CALLBACK_IND=Y.
 */
@Controller
public class CallbackController {

    @Autowired
    private CallBackService callbackService;

    @ResponseBody
    @RequestMapping("/callback")
    public String callback(HttpServletRequest request, @RequestBody(required = false) String body) {
        return callbackService.handleCallBack(request, body);
    }
}
