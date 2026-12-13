package com.fc.fc_ajdk.data.fcData;

import com.fc.fc_ajdk.core.crypto.Decryptor;
import com.fc.fc_ajdk.core.crypto.Encryptor;
import com.fc.fc_ajdk.core.crypto.KeyTools;
import com.fc.fc_ajdk.data.fchData.Cid;
import com.fc.fc_ajdk.utils.Hex;

import java.io.BufferedReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


import static com.fc.fc_ajdk.constants.FieldNames.SAVE_TIME;
import static com.fc.fc_ajdk.constants.FieldNames.ID;
import static com.fc.fc_ajdk.constants.FieldNames.IS_NOBODY;
import static com.fc.fc_ajdk.constants.FieldNames.LABEL;
import static com.fc.fc_ajdk.constants.FieldNames.PRI_KEY;
import static com.fc.fc_ajdk.constants.FieldNames.WATCH_ONLY;
import static com.fc.fc_ajdk.constants.Values.ASC;
import static com.fc.fc_ajdk.constants.Values.DESC;

public class KeyInfo extends Cid {
    public final static String TAG = "KeyInfo";
    public static final String KEY_INFO_FILE_PATH = "keyInfo.json";

    private String prikeyCipher;
    private String label;
    private Boolean watchOnly;
    private String saveTime;

    public static LinkedHashMap<String,Integer> getFieldWidthMap(){
        LinkedHashMap<String,Integer> map = new LinkedHashMap<>();
        map.put(ID,ID_DEFAULT_SHOW_SIZE);
        map.put(LABEL,ID_DEFAULT_SHOW_SIZE);
        map.put(SAVE_TIME,TIME_DEFAULT_SHOW_SIZE);
        map.put(IS_NOBODY,10);
        map.put(WATCH_ONLY,12);
        return map;
    }
    public static List<String> getTimestampFieldList(){
        return new ArrayList<>();
    }

    public static List<String> getSatoshiFieldList(){
        return new ArrayList<>();
    }
    public static Map<String, String> getHeightToTimeFieldMap() {
        return new HashMap<>();
    }

    public static KeyInfo createNew(byte[] symkey){
        FcSubject fcSubject = FcSubject.createNew();
        byte[] prikeyBytes = fcSubject.getPrikeyBytes();

        // Create CidInfo
        return KeyInfo.newKeyInfo(null, prikeyBytes, symkey);
    }

    public static Map<String, String> getShowFieldNameAsMap() {
        Map<String,String> map = new HashMap<>();
        map.put(ID,"FID");
        map.put(LABEL,"Label");
        map.put(SAVE_TIME,"Save Time");
        map.put(IS_NOBODY,"Nobody");
        map.put(WATCH_ONLY,"Watch Only");
        return map;
    }

    public static String getShowFieldName(String fieldName, String language) {
        switch (language.toLowerCase()) {
            case "zh":
            case "zh-cn":
                return getShowFieldNameZh(fieldName);
            case "en":
            default:
                return getShowFieldNameEn(fieldName);
        }
    }

    private static String getShowFieldNameEn(String fieldName) {
        return switch (fieldName) {
            case "id" -> "FID";
            case "label" -> "Label";
            case "prikeyCipher" -> "Prikey";
            case "watchOnly" -> "Watch Only";
            case "saveTime" -> "Save Time";
            case "isNobody" -> "Nobody";
            case "pubkey" -> "Pubkey";
            case "btcAddr" -> "BTC Address";
            case "ethAddr" -> "ETH Address";
            case "bchAddr" -> "BCH Address";
            case "ltcAddr" -> "LTC Address";
            case "dogeAddr" -> "DOGE Address";
            case "trxAddr" -> "TRX Address";
            case "birthHeight" -> "Birth Height";
            case "lastHeight" -> "Last Height";
            case "nameTime" -> "Name Time";
            case "balance" -> "Balance";
            case "cash" -> "Cash";
            case "income" -> "Income";
            case "expend" -> "Expend";
            case "cd" -> "CoinDays";
            case "cdd" -> "CoinDays Destroyed";
            case "reputation" -> "Reputation";
            case "hot" -> "Hot";
            case "weight" -> "Weight";
            default -> fieldName;
        };
    }

    private static String getShowFieldNameZh(String fieldName) {
        switch (fieldName) {
            case "id": return "FID";
            case "label": return "标签";
            case "prikeyCipher": return "私钥";
            case "watchOnly": return "观察";
            case "saveTime": return "保存时间";
            case "isNobody": return "明人";
            case "pubkey": return "公钥";
            case "btcAddr": return "BTC地址";
            case "ethAddr": return "ETH地址";
            case "bchAddr": return "BCH地址";
            case "ltcAddr": return "LTC地址";
            case "dogeAddr": return "DOGE地址";
            case "trxAddr": return "TRX地址";
            case "birthHeight": return "创建高度";
            case "lastHeight": return "最后高度";
            case "nameTime": return "命名时间";
            case "balance": return "余额";
            case "cash": return "钞票";
            case "income": return "收入";
            case "expend": return "支出";
            case "cd": return "币天";
            case "cdd": return "币天销毁";
            case "reputation": return "声誉";
            case "hot": return "热度";
            case "weight": return "权重";
            default: return fieldName;
        }
    }

    public static LinkedHashMap<String, Map<String, String>> getFieldNameMap() {
        LinkedHashMap<String, Map<String, String>> fieldMap = new LinkedHashMap<>();

        // Add KeyInfo fields first (lines 32-35)
        addFieldToMap(fieldMap, "prikeyCipher", "Private Key", "私钥");
        addFieldToMap(fieldMap, "label", "Label", "标签");
        addFieldToMap(fieldMap, "watchOnly", "Watch Only", "观察");
        addFieldToMap(fieldMap, "saveTime", "Save Time", "保存时间");

        // Add Cid fields by calling Cid.getFieldNameMap()
        fieldMap.putAll(Cid.getFieldNameMap());

        return fieldMap;
    }
    public static Map<String, String> getFieldOrderMap() {
        Map<String, String> map = new HashMap<>();
        map.put(SAVE_TIME,DESC);
        map.put(LABEL,ASC);
        return map;
    }

    public static List<String> getReplaceWithMeFieldList() {
        return new ArrayList<>();
    }

    //For create with user input
    public static LinkedHashMap<String, Object> getInputFieldDefaultValueMap() {
        LinkedHashMap<String, Object> map = new LinkedHashMap<>();
        map.put(PRI_KEY,"");
        map.put(LABEL,"");
        map.put(IS_NOBODY,false);
        return map;
    }


    public KeyInfo(){}
    public KeyInfo(byte[] prikey, byte[] symkey) {
        super();
//        this.prikeyBytes=prikey;
        this.prikeyCipher = Encryptor.encryptBySymkeyToJson(prikey, symkey);
        this.pubkey = Hex.toHex(KeyTools.prikeyToPubkey(prikey));
        this.id = KeyTools.prikeyToFid(prikey);
        makeAddresses();
    }

    public KeyInfo(String label, byte[] prikey, byte[] symkey) {
        super();
        this.prikeyBytes =prikey;
        if(symkey!=null)
            this.prikeyCipher = Encryptor.encryptBySymkeyToJson(prikey, symkey);
        if(label!=null&& !label.isEmpty())this.label = label;
        this.pubkey = Hex.toHex(KeyTools.prikeyToPubkey(prikey));
        this.id = KeyTools.prikeyToFid(prikey);
        makeAddresses();
    }

    public KeyInfo(String fid) {
        super();
        this.id = fid;
    }

    public KeyInfo(String label, String pubkey) {
        super();
        this.label = label;
        this.pubkey = pubkey;
        this.id = KeyTools.pubkeyToFchAddr(pubkey);
        this.watchOnly = true;
        makeAddresses();
    }

    public static KeyInfo newFromFid(String fid,String label){
        KeyInfo keyInfo = new KeyInfo();
        if(!KeyTools.isGoodFid(fid))return null;
        keyInfo.setLabel(label);
        keyInfo.setId(fid);
        keyInfo.setWatchOnly(true);
        keyInfo.makeAddrsFromId(fid);
        return keyInfo;
    }


    public void makeAddresses() {
        btcAddr = KeyTools.pubkeyToBtcAddr(pubkey);
        ethAddr = KeyTools.pubkeyToEthAddr(pubkey);
        bchAddr = KeyTools.pubkeyToBchBesh32Addr(pubkey);
        ltcAddr = KeyTools.pubkeyToLtcAddr(pubkey);
        dogeAddr = KeyTools.pubkeyToDogeAddr(pubkey);
        trxAddr = KeyTools.pubkeyToTrxAddr(pubkey);
    }

    /**
     * Fills what a stored key can be missing: a key restored from a backup, or saved by an
     * older version, may hold only its private key. The pubkey (and the FID, if absent) come
     * from the private key, decrypted from {@code prikeyCipher} with {@code symkey} when no
     * plain key is at hand; the chain addresses come from the pubkey, or from the FID alone
     * for a watch-only FID. A private key whose FID isn't this key's id is left alone.
     *
     * @return true if anything was added, so the caller knows to save the key
     */
    public boolean completeDerivedFields(byte[] symkey) {
        boolean changed = false;
        if (pubkey == null || pubkey.isEmpty()) {
            byte[] prikey = null;
            boolean decrypted = false;
            try {
                if (getPrikeyBytes() != null) prikey = KeyTools.getPrikey32(getPrikeyBytes());
                else if (getPrikey() != null) prikey = KeyTools.getPrikey32(getPrikey());
                else if (prikeyCipher != null && symkey != null) {
                    prikey = Decryptor.decryptPrikey(prikeyCipher, symkey);
                    decrypted = true;
                }
                if (prikey != null && prikey.length == 32) {
                    String fid = KeyTools.prikeyToFid(prikey);
                    if (id == null || id.isEmpty()) {
                        id = fid;
                    }
                    if (fid.equals(id)) {
                        pubkey = Hex.toHex(KeyTools.prikeyToPubkey(prikey));
                        changed = true;
                    }
                }
            } catch (Exception ignored) {
                // An unreadable key stays as it is.
            } finally {
                if (decrypted && prikey != null) com.fc.fc_ajdk.utils.BytesUtils.clearByteArray(prikey);
            }
        }
        if (pubkey != null && !pubkey.isEmpty()) {
            if (getBtcAddr() == null || getEthAddr() == null || getBchAddr() == null || getDogeAddr() == null) {
                makeAddresses();
                changed = true;
            }
        } else if (id != null && KeyTools.isGoodFid(id) && (getBtcAddr() == null || getBchAddr() == null)) {
            makeAddrsFromId(id);
            changed = true;
        }
        return changed;
    }

    public void makeAddrsFromId(String fid) {
        byte[] hash160 = KeyTools.addrToHash160(fid);

        btcAddr = KeyTools.hash160ToBtcAddr(hash160);
        bchAddr = KeyTools.hash160ToBchBech32Addr(hash160);
        ltcAddr = KeyTools.hash160ToLtcAddr(hash160);
        dogeAddr = KeyTools.hash160ToDogeAddr(hash160);
    }

    public static KeyInfo newKeyInfo(String label, byte[] prikey, byte[] symkey) {
        return new KeyInfo(label, prikey, symkey);
    }

    public static KeyInfo newKeyInfo(String label, String pubkey) {
        return new KeyInfo(label, pubkey);
    }

    /**
     * Converts a Cid object to a CidInfo object
     * @param cid The Cid object to convert
     * @return A new CidInfo object with all properties from the Cid object
     */
    public static KeyInfo fromCid(Cid cid) {
        if (cid == null) return null;
        
        KeyInfo keyInfo = new KeyInfo();
        keyInfo.setId(cid.getId());
        keyInfo.setCid(cid.getCid());
        keyInfo.setPubkey(cid.getPubkey());
        keyInfo.setMaster(cid.getMaster());
        keyInfo.setBalance(cid.getBalance());
        keyInfo.setCash(cid.getCash());
        keyInfo.setIncome(cid.getIncome());
        keyInfo.setExpend(cid.getExpend());
        keyInfo.setCd(cid.getCd());
        keyInfo.setCdd(cid.getCdd());
        keyInfo.setReputation(cid.getReputation());
        keyInfo.setHot(cid.getHot());
        keyInfo.setWeight(cid.getWeight());
        keyInfo.setGuide(cid.getGuide());
        keyInfo.setNoticeFee(cid.getNoticeFee());
        keyInfo.setHomepages(cid.getHomepages());
        keyInfo.setBtcAddr(cid.getBtcAddr());
        keyInfo.setEthAddr(cid.getEthAddr());
        keyInfo.setLtcAddr(cid.getLtcAddr());
        keyInfo.setDogeAddr(cid.getDogeAddr());
        keyInfo.setTrxAddr(cid.getTrxAddr());
        keyInfo.setBchAddr(cid.getBchAddr());
        keyInfo.setBirthHeight(cid.getBirthHeight());
        keyInfo.setNameTime(cid.getNameTime());
        keyInfo.setLastHeight(cid.getLastHeight());
        
        return keyInfo;
    }
    
    /**
     * Converts a Cid object to a CidInfo object and sets the prikeyCipher
     * @param cid The Cid object to convert
     * @param prikeyCipher The encrypted private key
     * @return A new CidInfo object with all properties from the Cid object and the provided prikeyCipher
     */
    public static KeyInfo fromCid(Cid cid, String prikeyCipher) {
        KeyInfo keyInfo = fromCid(cid);
        if (keyInfo != null) {
            keyInfo.setPrikeyCipher(prikeyCipher);
        }
        return keyInfo;
    }
    public String getPrikeyCipher() {
        return prikeyCipher;
    }

    public void setPrikeyCipher(String prikeyCipher) {
        this.prikeyCipher = prikeyCipher;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public Boolean getWatchOnly() {
        return watchOnly;
    }

    public void setWatchOnly(Boolean watchOnly) {
        this.watchOnly = watchOnly;
    }

    public byte[] decryptPrikey(byte[] symkey) {
        return Decryptor.decryptPrikey(prikeyCipher,symkey);
    }

    public String encryptPrikey(byte[] symkey) {
        if(prikeyBytes ==null || prikeyBytes.length==0)return null;
        this.prikeyCipher = Encryptor.encryptBySymkeyToJson(prikeyBytes, symkey);
        return this.prikeyCipher;
    }

    /**
     * Gets the isNobody flag
     * @return The isNobody flag value
     */
    public Boolean getIsNobody() {
        return isNobody;
    }

    public String getSaveTime() {
        return saveTime;
    }

    public void setSaveTime(String saveTime) {
        this.saveTime = saveTime;
    }
}
