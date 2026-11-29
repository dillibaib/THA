# Page snapshot

```yaml
- generic [active] [ref=e1]:
  - button "Open Next.js Dev Tools" [ref=e7] [cursor=pointer]:
    - img [ref=e8]
  - alert [ref=e11]
  - generic [ref=e12]:
    - group "Theme and appearance settings" [ref=e14]:
      - button "Switch to Blue theme" [pressed] [ref=e15]:
        - generic [ref=e17]: ✓
      - button "Switch to Teal theme" [ref=e18]
      - button "Switch to Amber theme" [ref=e20]
      - button "Switch to dark mode" [ref=e22]: 🌙
    - generic [ref=e23]:
      - heading "Log In" [level=1] [ref=e24]
      - generic [ref=e25]:
        - generic [ref=e26]:
          - generic [ref=e27]: Email
          - textbox "Email" [ref=e28]
        - generic [ref=e29]:
          - generic [ref=e30]: Password
          - generic [ref=e31]:
            - textbox "Password" [ref=e32]
            - button "Show password" [ref=e33]: Show
        - button "Log In" [ref=e34]
      - paragraph [ref=e35]:
        - text: Don't have an account?
        - link "Sign up" [ref=e36] [cursor=pointer]:
          - /url: /signup
```