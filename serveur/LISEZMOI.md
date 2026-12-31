# Base commune : mise en ligne sur Cloudflare

Offre gratuite, tout se fait sur le site, sans rien installer.

1. Compte sur dash.cloudflare.com.
2. **Storage & databases > D1** : créer une base `hideout-guide`. Les tables se créent toutes seules.
3. **Workers & Pages > Create** : un Worker `hideout-guide` (modèle « Hello World »), puis **Deploy**.
4. Dans le Worker, **Settings > Bindings > Add > D1** : nom de variable `DB`, base `hideout-guide`.
5. **Edit code** : remplacer tout le contenu par `worker.js`, puis **Deploy**.
6. Ouvrir `https://hideout-guide.ky0ru.workers.dev/decouvertes` : la page doit afficher `{"v":1,"raids":[],"items":{}}`.
7. Mettre cette adresse dans `Online.URL`, puis recompiler le mod.

Retirer les relevés d'un joueur (console SQL de la base D1) : `DELETE FROM raids WHERE joueur = '...'; DELETE FROM items WHERE joueur = '...';`

Vérifications : `bash serveur/test.sh`.
