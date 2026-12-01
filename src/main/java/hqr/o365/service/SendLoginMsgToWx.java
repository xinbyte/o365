package hqr.o365.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import hqr.o365.config.SecretCryptoService;
import hqr.o365.dao.TaMasterCdRepo;
import hqr.o365.domain.TaMasterCd;

@Service
public class SendLoginMsgToWx {

	private static final Logger log = LoggerFactory.getLogger(SendLoginMsgToWx.class);

	private final RestTemplate restTemplate = RestTemplateFactory.create(null);
	private final ObjectMapper objectMapper = new ObjectMapper();

	@Autowired
	private TaMasterCdRepo tmc;

	@Autowired
	private SecretCryptoService crypto;

	public boolean sendMsg(String remoteIP) {
		return sendMsg("unknown", remoteIP, "");
	}

	public boolean hasApprovers() {
		Optional<TaMasterCd> optApprovers = tmc.findById("WX_APPROVER_IDS");
		return optApprovers.isPresent()
				&& optApprovers.get().getCd() != null
				&& !optApprovers.get().getCd().trim().isEmpty();
	}

	public boolean sendMsg(String username, String remoteIP, String challengeCode) {
		return sendMsg(username, remoteIP, challengeCode, null, null);
	}

	public boolean sendMsg(String username, String remoteIP, String challengeCode,
			String wrappedDek, String adminPassword) {
		boolean status = false;
		if (!hasApprovers()) {
			return false;
		}

		String corpId = "";
		String corpSecret = "";
		String agentId = "";

		Optional<TaMasterCd> opt1 = tmc.findById("WX_CORPID");
		Optional<TaMasterCd> opt2 = tmc.findById("WX_CORPSECRET");
		Optional<TaMasterCd> opt3 = tmc.findById("WX_AGENTID");
		if (opt1.isPresent() && opt2.isPresent() && opt3.isPresent()) {
			corpId = opt1.get().getCd();
			String rawSecret = opt2.get().getCd();
			if (crypto.isUnlocked() || !crypto.isEncrypted(rawSecret)) {
				corpSecret = crypto.decrypt(rawSecret);
			} else if (wrappedDek != null && !wrappedDek.isEmpty() && adminPassword != null && !adminPassword.isEmpty()) {
				corpSecret = crypto.decryptWithWrappedDek(rawSecret, wrappedDek, adminPassword);
			} else {
				log.warn("Cannot decrypt WX_CORPSECRET while vault is locked");
				return false;
			}
			agentId = opt3.get().getCd();
		}

		if (corpId != null && corpSecret != null && agentId != null
				&& !corpId.isEmpty() && !corpSecret.isEmpty() && !agentId.isEmpty()) {
			String endpoint1 = UriComponentsBuilder.fromHttpUrl("https://qyapi.weixin.qq.com/cgi-bin/gettoken")
					.queryParam("corpid", corpId)
					.queryParam("corpsecret", corpSecret)
					.toUriString();
			try {
				ResponseEntity<String> response1 = restTemplate.exchange(
						endpoint1, HttpMethod.GET, new HttpEntity<String>("", new HttpHeaders()), String.class);
				JsonNode jo = response1.getBody() == null ? null : objectMapper.readTree(response1.getBody());
				String errcode = jo == null || !jo.hasNonNull("errcode") ? "" : jo.get("errcode").asText("");
				if ("0".equals(errcode)) {
					String token = jo.path("access_token").asText("");
					String endpoint2 = UriComponentsBuilder.fromHttpUrl("https://qyapi.weixin.qq.com/cgi-bin/message/send")
							.queryParam("access_token", token)
							.toUriString();

					String approvers = "";
					Optional<TaMasterCd> optApprovers = tmc.findById("WX_APPROVER_IDS");
					if (optApprovers.isPresent() && optApprovers.get().getCd() != null) {
						approvers = optApprovers.get().getCd().trim().replace(",", "|");
					}
					if (approvers.isEmpty()) {
						return false;
					}

					String codeHint = (challengeCode == null || challengeCode.isEmpty()) ? "Y" : ("Y " + challengeCode);
					String content = "用户 " + username + " (IP: " + remoteIP
							+ ") 请求登录 O365 管理系统，如批准请在 60 秒内回复 " + codeHint + "，否则请忽略或回复 N " + challengeCode;

					Map<String, Object> textObj = new LinkedHashMap<String, Object>();
					textObj.put("content", content);
					Map<String, Object> payload = new LinkedHashMap<String, Object>();
					payload.put("touser", approvers);
					payload.put("msgtype", "text");
					payload.put("agentid", Integer.parseInt(agentId.trim()));
					payload.put("text", textObj);
					payload.put("enable_duplicate_check", 1);
					payload.put("duplicate_check_interval", 3);

					HttpHeaders headers2 = new HttpHeaders();
					headers2.setContentType(MediaType.APPLICATION_JSON);
					ResponseEntity<String> response2 = restTemplate.exchange(
							endpoint2, HttpMethod.POST, new HttpEntity<String>(objectMapper.writeValueAsString(payload), headers2), String.class);

					JsonNode jo2 = response2.getBody() == null ? null : objectMapper.readTree(response2.getBody());
					String errcode2 = jo2 == null || !jo2.hasNonNull("errcode") ? "" : jo2.get("errcode").asText("");
					if ("0".equals(errcode2)) {
						status = true;
					}
				}
			} catch (Exception e) {
				log.warn("Failed to push WeChat login approval message: {}", e.getMessage());
			}
		}

		return status;
	}
}
