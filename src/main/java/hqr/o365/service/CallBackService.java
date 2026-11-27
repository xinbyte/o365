package hqr.o365.service;

import java.io.StringReader;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.servlet.http.HttpServletRequest;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import com.qq.weixin.mp.aes.AesException;
import com.qq.weixin.mp.aes.WXBizMsgCrypt;

import hqr.o365.config.SecretCryptoService;
import hqr.o365.dao.TaMasterCdRepo;
import hqr.o365.domain.TaMasterCd;

@Service
public class CallBackService {

	private static final long REPLAY_WINDOW_SECONDS = 300L;
	private static final int MAX_REPLAY_KEYS = 4096;

	private final Map<String, Long> seenNonces = new ConcurrentHashMap<String, Long>();

	@Autowired
	private TaMasterCdRepo tmc;

	@Autowired
	private SecretCryptoService crypto;

	@Autowired
	private WxLoginApprovalService approvalService;

	public String handleCallBack(HttpServletRequest request, String body) {
		String method = request.getMethod();
		String result = "";

		Optional<TaMasterCd> opt0 = tmc.findById("WX_CALLBACK_IND");
		if (!opt0.isPresent() || !"Y".equals(opt0.get().getCd())) {
			return result;
		}

		Optional<TaMasterCd> opt1 = tmc.findById("WX_CALLBACK_TOKEN");
		Optional<TaMasterCd> opt2 = tmc.findById("WX_CORPID");
		Optional<TaMasterCd> opt3 = tmc.findById("WX_CALLBACK_AESKEY");
		if (!opt1.isPresent() || !opt2.isPresent() || !opt3.isPresent()) {
			return result;
		}

		String sToken = crypto.decrypt(opt1.get().getCd());
		String sCorpID = opt2.get().getCd();
		String sEncodingAESKey = crypto.decrypt(opt3.get().getCd());

		if ("GET".equals(method)) {
			String sVerifyMsgSig = request.getParameter("msg_signature");
			String sVerifyTimeStamp = request.getParameter("timestamp");
			String sVerifyNonce = request.getParameter("nonce");
			String sVerifyEchoStr = request.getParameter("echostr");
			if (!isFreshTimestamp(sVerifyTimeStamp)) {
				return "";
			}
			try {
				WXBizMsgCrypt wxcpt = new WXBizMsgCrypt(sToken, sEncodingAESKey, sCorpID);
				result = wxcpt.VerifyURL(sVerifyMsgSig, sVerifyTimeStamp, sVerifyNonce, sVerifyEchoStr);
			} catch (AesException e) {
				result = "";
			}
		} else if ("POST".equals(method)) {
			String sReqMsgSig = request.getParameter("msg_signature");
			String sReqTimeStamp = request.getParameter("timestamp");
			String sReqNonce = request.getParameter("nonce");
			if (!isFreshAndUnique(sReqTimeStamp, sReqNonce)) {
				return "ok";
			}
			try {
				WXBizMsgCrypt wxcpt = new WXBizMsgCrypt(sToken, sEncodingAESKey, sCorpID);
				String sMsg = wxcpt.DecryptMsg(sReqMsgSig, sReqTimeStamp, sReqNonce, body);

				DocumentBuilder db = newSecureDocumentBuilder();
				Document document = db.parse(new InputSource(new StringReader(sMsg)));

				Element root = document.getDocumentElement();
				NodeList nodelist1 = root.getElementsByTagName("FromUserName");
				NodeList nodelist2 = root.getElementsByTagName("Content");
				if (nodelist1.getLength() > 0 && nodelist2.getLength() > 0) {
					String sender = nodelist1.item(0).getTextContent();
					String content = nodelist2.item(0).getTextContent();
					if (isAuthorizedApprover(sender)) {
						approvalService.resolveReply(content);
					}
				}
			} catch (Exception e) {
				// Ignore invalid callback payload without leaking stack traces.
			}
			result = "ok";
		} else {
			result = "Method not supported";
		}

		return result;
	}

	private boolean isFreshTimestamp(String timestamp) {
		if (timestamp == null || timestamp.trim().isEmpty()) {
			return false;
		}
		try {
			long ts = Long.parseLong(timestamp.trim());
			long nowSec = System.currentTimeMillis() / 1000L;
			return Math.abs(nowSec - ts) <= REPLAY_WINDOW_SECONDS;
		} catch (NumberFormatException ex) {
			return false;
		}
	}

	private boolean isFreshAndUnique(String timestamp, String nonce) {
		if (!isFreshTimestamp(timestamp) || nonce == null || nonce.trim().isEmpty()) {
			return false;
		}
		long now = System.currentTimeMillis();
		if (seenNonces.size() >= MAX_REPLAY_KEYS) {
			seenNonces.entrySet().removeIf(entry -> entry.getValue() <= now);
			if (seenNonces.size() >= MAX_REPLAY_KEYS) {
				return false;
			}
		}
		String key = timestamp.trim() + ":" + nonce.trim();
		return seenNonces.putIfAbsent(key, now + REPLAY_WINDOW_SECONDS * 1000L) == null;
	}

	private boolean isAuthorizedApprover(String sender) {
		if (sender == null || sender.trim().isEmpty()) {
			return false;
		}
		Optional<TaMasterCd> opt = tmc.findById("WX_APPROVER_IDS");
		if (!opt.isPresent() || opt.get().getCd() == null || opt.get().getCd().trim().isEmpty()) {
			return false;
		}
		Set<String> allowed = new HashSet<String>();
		for (String part : opt.get().getCd().split("[,|;\\s]+")) {
			String trimmed = part.trim();
			if (!trimmed.isEmpty()) {
				allowed.add(trimmed);
			}
		}
		return allowed.contains(sender.trim());
	}

	private DocumentBuilder newSecureDocumentBuilder() throws Exception {
		DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
		dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
		dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
		dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
		dbf.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
		dbf.setXIncludeAware(false);
		dbf.setExpandEntityReferences(false);
		return dbf.newDocumentBuilder();
	}
}
