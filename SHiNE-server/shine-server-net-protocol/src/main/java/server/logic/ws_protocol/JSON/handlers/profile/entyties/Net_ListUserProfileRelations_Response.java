package server.logic.ws_protocol.JSON.handlers.profile.entyties;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import java.util.*;
public class Net_ListUserProfileRelations_Response extends Net_Response {
    private String login; private String listType; private List<UserItem> users=new ArrayList<>();
    public String getLogin(){return login;} public void setLogin(String v){login=v;}
    public String getListType(){return listType;} public void setListType(String v){listType=v;}
    public List<UserItem> getUsers(){return users;} public void setUsers(List<UserItem> v){users=v;}
    public static class UserItem {
        private String login,firstName,lastName,avatarAr,avatarPr,accountRole,shineStatus,relationType;
        private boolean primaryConfirmed,shineConfirmed; private int primaryConfirmationsCount,shineConfirmationsCount;
        public String getLogin(){return login;} public void setLogin(String v){login=v;}
        public String getFirstName(){return firstName;} public void setFirstName(String v){firstName=v;}
        public String getLastName(){return lastName;} public void setLastName(String v){lastName=v;}
        public String getAvatarAr(){return avatarAr;} public void setAvatarAr(String v){avatarAr=v;}
        public String getAvatarPr(){return avatarPr;} public void setAvatarPr(String v){avatarPr=v;}
        public String getAccountRole(){return accountRole;} public void setAccountRole(String v){accountRole=v;}
        public String getShineStatus(){return shineStatus;} public void setShineStatus(String v){shineStatus=v;}
        public String getRelationType(){return relationType;} public void setRelationType(String v){relationType=v;}
        public boolean isPrimaryConfirmed(){return primaryConfirmed;} public void setPrimaryConfirmed(boolean v){primaryConfirmed=v;}
        public boolean isShineConfirmed(){return shineConfirmed;} public void setShineConfirmed(boolean v){shineConfirmed=v;}
        public int getPrimaryConfirmationsCount(){return primaryConfirmationsCount;} public void setPrimaryConfirmationsCount(int v){primaryConfirmationsCount=v;}
        public int getShineConfirmationsCount(){return shineConfirmationsCount;} public void setShineConfirmationsCount(int v){shineConfirmationsCount=v;}
    }
}
