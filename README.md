# Hideout Guide

Mod Fabric client pour **Hideout** (playhideout.com), Minecraft 26.3. Projet communautaire, non officiel.

- Repère les items à garder selon ta planque et tes quêtes, dans l'inventaire et dans les menus du serveur.
- Rose : il t'en faut et aucun marchand connu n'en vend. Bleu : introuvable à l'achat et utile pour un trade.
- Maj sur un item : qui l'achète, qui le vend, s'il faut le looter, quelle créature le lâche.
- Valeur du sac en raid et item à jeter en premier.
- Coût restant de chaque amélioration de la planque.
- Quêtes suivies d’après les annonces du serveur : étape, items, lieux, historique, quête épinglée en raid.
- Bilan de chaque raid et liste de ce que tu peux rendre.
- Mini-carte et waypoints, uniquement en raid ; la carte s’arrête aux bordures du terrain.
- Sorties retenues au fil des raids : flèche verte pour celles de ce raid, rouge et transparente pour les autres. Au survol d’un départ sur la carte : les sorties déjà obtenues depuis là.
- Radio : attente exacte en grand sous la minimap.
- Points de départ, en carré bleu sur la grande carte.
- Relevé des fouilles en raid (coffres, meubles, corps avec le nom du mob) : coordonnées et contenu, gardés sur ton PC dans `config/hideoutguide/conteneurs.json`.
- Taux de loot calculés d’après tes propres fouilles, par type de coffre : onglet Raids, ou Maj sur un item.
- Récap de chaque raid, affiché aussi sous l’écran « Dernier raid » : trajet sur la carte, fouilles, loot pris, dégâts subis et infligés, kills.
- Carte aux couleurs du pack du serveur.

En français si le jeu est en français, en anglais sinon.

## Installation

1. Télécharge `hideout-guide-X.jar` sur la page [Releases](https://github.com/Ky0ru/hideout-guide/releases/latest).
2. Ferme Minecraft et dépose le fichier dans le dossier `mods` de ton profil Fabric 26.3.
3. Pour une mise à jour, retire l'ancien fichier `hideout-guide` du dossier : deux versions en même temps empêchent le jeu de démarrer.

Le mod signale les nouvelles versions au lancement, avec un bouton vers cette page. Il n'installe rien tout seul.

| Touche | Action |
| --- | --- |
| H | Progression et paramètres |
| J | Enregistrer un menu du serveur (marchand, planque) |
| K | Classer un item à la main |
| L | Panneau des items à garder |
| B | Poser un waypoint |
| Y | Carte |

Elles se changent dans Options > Contrôles.

## Données

Aucune clé n'est nécessaire : la base est livrée avec le mod, et la version de ce projet est téléchargée à chaque lancement
(`src/main/resources/donnees`). 
Par défaut, le mod partage aussi ce qu'il relève en raid avec les autres joueurs du mod, sur un petit serveur du projet : départ, sorties, créatures, contenu des fouilles, fiches et prix des items.
Ces envois portent un identifiant tiré au hasard, jamais ton pseudo. Ta progression, tes quêtes et tes waypoints ne sont jamais envoyés. Tout se coupe dans les paramètres du mod (touche H).

À la première connexion au serveur, le mod relit les logs du jeu sur ton PC pour retrouver tes quêtes déjà annoncées. Seules les annonces de quête en sont gardées.

Pour des prix plus frais, tu peux enregistrer ta propre clé API Qore dans les paramètres du mod (facultatif). Elle reste sur ton PC.

## Développement

`build.ps1` compile et lance les tests, `gametest.ps1` joue un scénario dans un vrai Minecraft, `donnees.ps1` met la base à jour.
