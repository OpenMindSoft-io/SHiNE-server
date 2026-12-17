package server.logic.ws_protocol.JSON.handlers.profile.entyties;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
public class Net_ListUserProfileRelations_Request extends Net_Request {
    private String login; private String listType; private Integer limit; private Integer offset;
    public String getLogin(){return login;} public void setLogin(String v){login=v;}
    public String getListType(){return listType;} public void setListType(String v){listType=v;}
    public Integer getLimit(){return limit;} public void setLimit(Integer v){limit=v;}
    public Integer getOffset(){return offset;} public void setOffset(Integer v){offset=v;}
}
