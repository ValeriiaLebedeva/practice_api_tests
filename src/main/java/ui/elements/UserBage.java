package ui.elements;

import com.codeborne.selenide.SelenideElement;
import lombok.Getter;

@Getter
public class UserBage extends BaseElement {
    private String username;
    private String role;

    public UserBage(SelenideElement element) {
        super(element);
        String[] lines = element.getText().split("\n");
        username = lines[0];
        role = lines[1];
    }
}
